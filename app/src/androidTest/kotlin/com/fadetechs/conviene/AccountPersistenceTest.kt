package com.fadetechs.conviene

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AccountPersistenceTest {
    @Test fun v1MigrationPreservesRecordsAndScopeCanBeClaimedWithoutChangingPayload()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="conviene-isolated-migration-test.db"
        context.deleteDatabase(name)
        val payload=codec.encodeToString(DriverConfig())
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name),null).use {db->
            db.execSQL("CREATE TABLE records (id TEXT NOT NULL,kind TEXT NOT NULL,timestamp INTEGER NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(id,kind))")
            db.execSQL("CREATE INDEX index_records_kind_timestamp ON records(kind,timestamp)")
            db.execSQL("INSERT INTO records VALUES ('legacy-offer','offer',123,?)",arrayOf(payload));db.version=1
        }
        val database=Room.databaseBuilder(context,ConvieneDatabase::class.java,name).addMigrations(ACCOUNT_MIGRATION).build()
        try {
            assertEquals(1,database.records().legacyCount())
            database.records().claimLegacy(accountOwner("owner-a"))
            assertEquals(payload,database.records().observe(accountOwner("owner-a")).first().single().payload)
            assertTrue(database.records().observe(accountOwner("owner-b")).first().isEmpty())
            assertEquals(0,database.records().legacyCount())
            assertTrue(database.marketQueue().batch(accountOwner("owner-a")).isEmpty())
        } finally {database.close();context.deleteDatabase(name)}
    }
    @Test fun localIdentityAndPreferencesAreIsolatedAcrossSignOutAndAccountChanges()=runBlocking {
        val prefs=Preferences(ApplicationProvider.getApplicationContext())
        prefs.bindAccount("isolated-owner-a",false)
        val config=DriverConfig(efficiency=10.0,energyPrice=decimal("24"),dailyGoal=decimal("800"),greenKm=decimal("9"),yellowKm=decimal("7"),greenHour=decimal("180"),yellowHour=decimal("140"))
        prefs.saveConfig(config);prefs.saveMarketConsent(ContributionConsent(true,"mx-tampico","test-version"));prefs.setScreenReadingConsent(true)
        prefs.clearIdentity()
        assertNull(prefs.account.first())
        prefs.bindAccount("isolated-owner-b",false)
        var blocked=false
        try {withContext(OwnerScope(accountOwner("isolated-owner-a"))){prefs.saveConfig(config)}}catch(_:IllegalArgumentException){blocked=true}
        assertTrue("A delayed operation from another account must be rejected",blocked)
        assertFalse(prefs.config.first().configured);assertFalse(prefs.marketConsent.first().enabled);assertFalse(prefs.screenReadingConsent.first())
        prefs.bindAccount("isolated-owner-a",false)
        assertEquals("isolated-owner-a",prefs.account.first())
        assertEquals(config.copy(configured=true),prefs.config.first())
        assertTrue(prefs.screenReadingConsent.first())
        prefs.saveMarketConsent(ContributionConsent(false,"mx-tampico"));prefs.bindAccount("instrumentation-driver",false)
    }
}
