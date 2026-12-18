package dev.ricketymajor.spindle

import android.content.Context
import android.os.Environment
import android.util.Log
import androidx.room.Room
import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.LibraryDatabase
import dev.ricketymajor.spindle.library.Scanner
import dev.ricketymajor.spindle.playback.Playback
import dev.ricketymajor.spindle.playback.Saved
import dev.ricketymajor.spindle.userdata.PlayLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File

/** Manual DI: everything long-lived is created once, here. */
class AppContainer(context: Context) {
    val root = File(Environment.getExternalStorageDirectory(), "Music/Spindle/Biblioteca")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
        .fallbackToDestructiveMigration(dropAllTables = true) // an index: the next scan rebuilds it
        .build()
    val scanner = Scanner(root, db.tracks())

    /** The library in memory, rebuilt off the main thread whenever the index changes. */
    val catalog: StateFlow<Catalog?> = db.tracks().all()
        .map { Catalog(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** The single entry point to playback (design F2). Main thread. */
    val playback = Playback(
        context.applicationContext,
        catalog,
        Saved(File(context.filesDir, "sonando.json"), onError = { Log.w("SpindlePlay", "sonando.json: ${it.javaClass.simpleName}") }),
        scope,
        PlayLog(File(root.parentFile, "Datos/escuchas.tsv"), onError = { Log.w("SpindlePlay", "escuchas.tsv: ${it.javaClass.simpleName}") }),
    )
}
