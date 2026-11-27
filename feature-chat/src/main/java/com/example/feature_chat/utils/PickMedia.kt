package com.example.feature_chat.utils

import android.net.Uri

data class PickedMedia(
    val uri: Uri,
    val type: String,
    val name: String? = null
)