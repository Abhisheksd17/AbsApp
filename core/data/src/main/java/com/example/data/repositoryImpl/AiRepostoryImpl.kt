package com.example.data.repositoryImpl

import android.util.Log
import com.example.data.mapper.AiMapper
import com.example.data.wrapper.BaseApiResponse
import com.example.database.dao.AiDao
import com.example.database.entity.AiMessageEntity
import com.example.domain.data.NetworkResult
import com.example.domain.repository.AiRepository
import com.example.model.ai.AiConversationSummary
import com.example.model.ai.AiMessageUiModel
import com.example.model.ai.ChatMediaRequestDto
import com.example.model.ai.ChatRequestDto
import com.example.model.ai.ChatResponse
import com.example.network.AiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "AiRepositoryImpl"

class AiRepostoryImpl @Inject constructor(
    private val apiService: AiService,
    private val aiDao: AiDao,
    private val mapper: AiMapper
): AiRepository, BaseApiResponse() {


    override fun getAllConversations(): Flow<List<AiConversationSummary>> {
        return aiDao.getAllConversations()
    }

    override suspend fun togglePinConversation(conversationId: String, isPinned: Boolean) {
        aiDao.updatePinStatus(conversationId, isPinned)
    }

    override fun getAiMessage(conversation: String): Flow<NetworkResult<List<AiMessageUiModel>>> {
        return aiDao.getConversationMessage(conversation)
            .map { list ->
                val uiModels = mapper.entityListToUiModelList(list)
                NetworkResult.Success(uiModels) as NetworkResult<List<AiMessageUiModel>>
            }
            .catch { e ->
                emit(NetworkResult.Error(e.message ?: "Unknown error"))
            }
    }

    override suspend fun sendAiMessage(
        chatRequestDto: ChatRequestDto
    ): NetworkResult<ChatResponse> = withContext(Dispatchers.IO) {

        val conversationId = chatRequestDto.conversationId?.takeIf { it.isNotBlank() }
            ?: java.util.UUID.randomUUID().toString()
        val requestWithId = chatRequestDto.copy(conversationId = conversationId)

        with(mapper) {
            val userMsg = requestWithId.toUserMessageEntity()
            aiDao.insertMessageResponse(userMsg)
        }

        val aiMessageId = java.util.UUID.randomUUID().toString()
        var assistantMsg = AiMessageEntity(
            messageId = aiMessageId,
            conversationId = conversationId,
            role = "assistant",
            message = "",
            status = "SENDING"
        )
        aiDao.insertMessageResponse(assistantMsg)

        try {
            val response = apiService.chatWithAiStream(requestWithId)
            val responseBody = response.body()

            if (response.isSuccessful && responseBody != null) {
                val reader = BufferedReader(InputStreamReader(responseBody.byteStream()))
                val accumulatedText = StringBuilder()
                var line: String?

                while (reader.readLine().also { line = it } != null) {
                    val rawLine = line ?: continue
                    val currentLine = rawLine.trim()
                    if (currentLine.isEmpty()) continue

                    // Skip SSE header and metadata lines (e.g. event: chunk, event: done, id: 1)
                    if (currentLine.startsWith("event:") ||
                        currentLine.startsWith("id:") ||
                        currentLine.startsWith("retry:") ||
                        currentLine.startsWith(":")
                    ) {
                        continue
                    }

                    val content = if (currentLine.startsWith("data:")) {
                        currentLine.removePrefix("data:").trim()
                    } else if (rawLine.startsWith("data: ")) {
                        rawLine.removePrefix("data: ")
                    } else {
                        currentLine
                    }

                    if (content == "[DONE]" || content.equals("done", ignoreCase = true)) break

                    val token = extractTokenFromSseContent(content)
                    val backendConvId = extractConversationIdFromSseContent(content)
                    val activeConvId = backendConvId ?: conversationId

                    if (token.isNotEmpty()) {
                        val currentText = accumulatedText.toString()
                        when {
                            token == currentText -> {
                                // Ignore exact duplicate chunk
                            }
                            currentText.isNotEmpty() && token.startsWith(currentText) -> {
                                // Cumulative payload (backend sends accumulated text up to current chunk)
                                accumulatedText.clear()
                                accumulatedText.append(token)
                            }
                            currentText.isNotEmpty() && currentText.startsWith(token) -> {
                                // Ignore prefix chunk if full text was already received
                            }
                            else -> {
                                // Incremental delta chunk
                                accumulatedText.append(token)
                            }
                        }

                        assistantMsg = assistantMsg.copy(
                            conversationId = activeConvId,
                            message = accumulatedText.toString(),
                            status = "SENDING"
                        )
                        aiDao.insertMessageResponse(assistantMsg)
                    }
                }

                val finalMessageText = accumulatedText.toString()
                assistantMsg = assistantMsg.copy(
                    message = finalMessageText,
                    status = "SENT"
                )
                aiDao.insertMessageResponse(assistantMsg)

                val chatResponse = ChatResponse(
                    conversationId = conversationId,
                    messageId = aiMessageId,
                    role = "assistant",
                    message = finalMessageText,
                    attachments = emptyList(),
                    status = "SENT"
                )
                return@withContext NetworkResult.Success(chatResponse)
            } else {
                val fallbackResult = safeApiCall {
                    apiService.chatWithAi(requestWithId)
                }
                if (fallbackResult is NetworkResult.Success && fallbackResult.data != null) {
                    val dto = fallbackResult.data!!
                    with(mapper) {
                        aiDao.insertMessageResponse(dto.toMessageEntity())
                        aiDao.insertAttachmentsResponse(dto.toAttachmentEntities())
                    }
                    return@withContext NetworkResult.Success(dto)
                }

                val errorMessage = response.message().ifBlank { fallbackResult.message ?: "Network Fetch Failed" }
                assistantMsg = assistantMsg.copy(
                    message = "⚠️ Error: $errorMessage",
                    status = "ERROR"
                )
                aiDao.insertMessageResponse(assistantMsg)
                return@withContext NetworkResult.Error(errorMessage)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Error during AI streaming", e)
            val errorMessage = e.message ?: "Network Fetch Failed"
            assistantMsg = assistantMsg.copy(
                message = "⚠️ Error: $errorMessage",
                status = "ERROR"
            )
            aiDao.insertMessageResponse(assistantMsg)
            return@withContext NetworkResult.Error(errorMessage)
        }
    }

    private fun extractTokenFromSseContent(content: String): String {
        if (content.isBlank()) return ""
        return try {
            val json = JSONObject(content)
            val dataObj = json.optJSONObject("data")
            if (dataObj != null) {
                when {
                    dataObj.has("message") -> return dataObj.getString("message")
                    dataObj.has("text") -> return dataObj.getString("text")
                    dataObj.has("content") -> return dataObj.getString("content")
                    dataObj.has("delta") -> return dataObj.getString("delta")
                }
            } else if (json.has("data") && json.get("data") is String) {
                return json.getString("data")
            }

            when {
                json.has("delta") -> json.getString("delta")
                json.has("text") -> json.getString("text")
                json.has("content") -> json.getString("content")
                json.has("message") -> json.getString("message")
                else -> content
            }
        } catch (_: Exception) {
            content
        }
    }

    private fun extractConversationIdFromSseContent(content: String): String? {
        if (content.isBlank()) return null
        return try {
            val json = JSONObject(content)
            val dataObj = json.optJSONObject("data")
            if (dataObj != null && dataObj.has("conversationId")) {
                dataObj.getString("conversationId")
            } else if (json.has("conversationId")) {
                json.getString("conversationId")
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun sendAiAttachments(chatRequest: ChatMediaRequestDto): NetworkResult<ChatResponse> {
        val conversationId = chatRequest.conversationId ?: ""
        with(mapper) {
            val userMsgId = java.util.UUID.randomUUID().toString()
            val userMsg = chatRequest.toUserMessageEntity(userMsgId)
            val userAttachments = chatRequest.toUserAttachmentEntities(userMsgId)
            aiDao.insertMessageResponse(userMsg)
            if (userAttachments.isNotEmpty()) {
                aiDao.insertAttachmentsResponse(userAttachments)
            }
        }

        val conversationIdBody = chatRequest.conversationId?.takeIf { it.isNotBlank() }
            ?.toRequestBody("text/plain".toMediaTypeOrNull())

        val messageBody = chatRequest.message?.takeIf { it.isNotBlank() }
            ?.toRequestBody("text/plain".toMediaTypeOrNull())

        val fileParts = chatRequest.files.map { file ->
            val mimeType = getMimeType(file)
            val requestBody = file.asRequestBody(mimeType.toMediaTypeOrNull())
            MultipartBody.Part.createFormData("files", file.name, requestBody)
        }.takeIf { it.isNotEmpty() }

        val result = safeApiCall {
            apiService.chatWithAiMultiModal(
                conversationId = conversationIdBody,
                message = messageBody,
                files = fileParts
            )
        }
        if (result is NetworkResult.Success) {
            result.data?.let { dto ->
                with(mapper) {
                    aiDao.insertMessageResponse(dto.toMessageEntity())
                    aiDao.insertAttachmentsResponse(dto.toAttachmentEntities())
                }
                return NetworkResult.Success(dto)
            }
        }
        val errorMessage = result.message ?: "Network Fetch Failed"
        aiDao.insertMessageResponse(
            AiMessageEntity(
                messageId = java.util.UUID.randomUUID().toString(),
                conversationId = conversationId,
                role = "assistant",
                message = "⚠️ Error: $errorMessage",
                status = "ERROR"
            )
        )
        return NetworkResult.Error(errorMessage)
    }

    private fun getMimeType(file: File): String {
        val extension = file.extension.lowercase()
        return when (extension) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    override suspend fun deleteAiMessage(conversationId: String): NetworkResult<Unit> {
        val result = safeApiCall { apiService.deleteConversation(conversationId) }
        if (result is NetworkResult.Success) {
            aiDao.deleteMessage(conversationId)
            return NetworkResult.Success(Unit)
        }
        return NetworkResult.Error(result.message ?: "Network Fetch Failed")
    }


}

