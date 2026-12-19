package uk.mahiro.journal.core

import android.content.Context

/* Everything the app reads before its first page: the settings, the lock,
   the words, the journal and the catalogue. The app opens them as it
   starts; a widget or a live update may open them first, in the
   background, when nothing of the app is running. Either way it's done
   once. With the lock on, the background opens nothing private: the
   journal stays sealed until the code is typed in the app. */
object Boot {
    private var settings = false

    /** The settings and the lock: nothing private. */
    @Synchronized
    fun settings(context: Context) {
        if (settings) return
        val app = context.applicationContext
        Store.open(app)
        Features.open(app)
        Vault.open(app)
        settings = true
    }

    /** The settings as the activity reads them each time it's made. */
    @Synchronized
    fun settingsAgain(context: Context) {
        settings = false
        settings(context)
    }

    /** The words, the catalogue, and the journal unless it's locked. Blocking: off the main thread. */
    @Synchronized
    fun all(context: Context) {
        settings(context)
        if (Catalogue.ready) return
        val app = context.applicationContext
        val read = { path: String -> app.assets.open(path).bufferedReader().use { it.readText() } }
        Words.speak(Lang.of(Store.langTag) ?: Lang.device(), read)
        if (!Vault.shut) openPrivate(app)
        Catalogue.open(read)
    }

    /** What the lock seals, read once it's open. */
    fun openPrivate(context: Context) {
        Store.openSealed()
        Person.open(context)
        Journal.open(context.filesDir)
    }

    /** Whether the journal can be read outside the app: it's open, and no lock is set. Blocking. */
    fun readable(context: Context): Boolean {
        all(context)
        return !Vault.on && !Vault.shut
    }
}
