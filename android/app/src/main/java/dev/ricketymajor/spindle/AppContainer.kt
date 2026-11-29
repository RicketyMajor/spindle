package dev.ricketymajor.spindle

import android.content.Context
import android.os.Environment
import androidx.room.Room
import dev.ricketymajor.spindle.library.LibraryDatabase
import dev.ricketymajor.spindle.library.Scanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Manual DI: everything long-lived is created once, here. */
class AppContainer(context: Context) {
    val root = File(Environment.getExternalStorageDirectory(), "Music/Spindle/Biblioteca")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
        .fallbackToDestructiveMigration(dropAllTables = true) // an index: the next scan rebuilds it
        .build()
    val scanner = Scanner(root, db.tracks())
}
