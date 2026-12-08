package com.example.reproductormusica.utils

import android.net.Uri

fun Uri.sanitizedFileName(): String =
    MetadataCleaner.cleanFileName(toString()).ifBlank { "Canción desconocida" }

fun String.sanitizedFileName(): String =
    MetadataCleaner.cleanFileName(this).ifBlank { "Canción desconocida" }
