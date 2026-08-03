package com.example.musiczui

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

// 1. Nuestro "modelo" para representar una canción
data class Song(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val duration: Long,
)

// 2. Función para obtener las canciones del sistema
fun getLocalSongs(context: Context): List<Song> {
    val songList = mutableListOf<Song>()

    // Definimos qué columnas queremos extraer (equivalente a un SELECT en SQL)
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DURATION
    )

    // Filtramos para que solo nos devuelva música (equivalente a WHERE)
    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"

    // Ordenamos alfabéticamente por título (equivalente a ORDER BY)
    val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

    // Ejecutamos la query
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        projection,
        selection,
        null,
        sortOrder
    )?.use { cursor -> // El 'use' se encarga de cerrar el cursor automáticamente (como el 'with' en Python)

        // Obtenemos los índices de las columnas en el cursor
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

        // Iteramos fila por fila
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idColumn)
            val title = cursor.getString(titleColumn) ?: "Desconocido"
            val artist = cursor.getString(artistColumn) ?: "Desconocido"
            val duration = cursor.getLong(durationColumn)

            // Construimos la URI real que ExoPlayer necesitará para reproducir el audio
            val contentUri: Uri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                id
            )

            // Agregamos la canción a nuestra lista
            songList.add(Song(id, contentUri, title, artist, duration))
        }
    }

    return songList
}