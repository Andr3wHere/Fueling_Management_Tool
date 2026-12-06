package cz.ddt.fuelingmanagementtool.seed

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Spouštěč seed skriptu – existuje POUZE v debug buildu (src/debug).
 *
 * Android vytvoří ContentProvider automaticky při každém startu aplikace,
 * takže se seed spustí bez jakékoli úpravy kódu v src/main.
 * Žádná data neposkytuje – slouží jen jako "háček" při startu.
 */
class SeedTriggerProvider : ContentProvider() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate(): Boolean {
        val appContext = context?.applicationContext ?: return false

        scope.launch {
            try {
                val database = EntryPointAccessors
                    .fromApplication(appContext, SeedEntryPoint::class.java)
                    .database()

                if (TestDataSeed.seedIfEmpty(database)) {
                    Log.i(TAG, "Databáze byla prázdná – testovací data vložena.")
                } else {
                    Log.i(TAG, "Databáze není prázdná – seed přeskočen.")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Vložení testovacích dat selhalo.", e)
            }
        }
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    private companion object {
        const val TAG = "TestDataSeed"
    }
}