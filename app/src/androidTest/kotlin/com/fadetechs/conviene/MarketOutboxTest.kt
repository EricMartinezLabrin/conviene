package com.fadetechs.conviene

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import org.junit.Test
import org.junit.Assert.*

class MarketOutboxTest {
    @Test fun queueBoundsAndAcknowledgementsPreserveOtherOwnersAndNewerRevisions()=runBlocking {
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),ConvieneDatabase::class.java).build()
        try {
            db.withTransaction {repeat(10001){db.marketQueue().put(QueuedMarketOffer("$it","owner-a",1,it.toLong(),"{}"))}}
            db.marketQueue().put(QueuedMarketOffer("0","owner-b",1,0,"{}"));db.marketQueue().trim("owner-a")
            val count=db.openHelper.readableDatabase.query("SELECT count(*) FROM market_queue WHERE owner='owner-a'").use {it.moveToFirst();it.getInt(0)}
            assertEquals(10000,count);assertEquals(1,db.marketQueue().batch("owner-b").size)
            db.marketQueue().put(QueuedMarketOffer("revision","owner-a",2,10002,"{}"))
            db.marketQueue().acknowledge("owner-a","revision",1)
            db.marketQueue().expire(10001)
            assertEquals("revision",db.marketQueue().batch("owner-a").single().eventId)
            assertTrue(db.marketQueue().batch("owner-b").isEmpty())
        }finally{db.close()}
    }
    @Test fun queueDeduplicatesAfterAcknowledgementAndPreservesConfirmation()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>();val prefs=Preferences(context)
        prefs.bindAccount("outbox-fixture",false)
        val owner=accountOwner("outbox-fixture")
        val db=Room.inMemoryDatabaseBuilder(context,ConvieneDatabase::class.java).build()
        try {
            val outbox=MarketOutbox(db,prefs,context)
            val offer=Offer(platform=Platform.INDRIVE,country=Country.MX,fare=decimal("100"),pickupKm=1.0,tripKm=9.0,pickupMinutes=null,tripMinutes=null)
            val evaluation=Profitability.evaluate(offer,DriverConfig(efficiency=10.0,energyPrice=decimal("24"),greenKm=decimal("10"),yellowKm=decimal("7"),greenHour=decimal("200"),yellowHour=decimal("140"),dailyGoal=decimal("800")))
            prefs.saveMarketConsent(ContributionConsent(false,null));outbox.offer(evaluation,schedule=false)
            assertTrue(db.marketQueue().batch(owner).isEmpty())
            prefs.saveMarketConsent(ContributionConsent(true,"mx-tampico","fixture",System.currentTimeMillis()-1000))
            outbox.offer(evaluation,schedule=false)
            val queued=db.marketQueue().batch(owner).single()
            db.marketQueue().acknowledge(owner,queued.eventId,queued.revision)
            outbox.offer(evaluation,schedule=false)
            assertTrue(db.marketQueue().batch(owner).isEmpty())
            outbox.offer(evaluation,MarketState.COMPLETED_CONFIRMED,schedule=false)
            val completed=db.marketQueue().batch(owner).single()
            outbox.offer(evaluation,MarketState.RECEIVED,schedule=false)
            assertEquals(completed,db.marketQueue().batch(owner).single())
            assertEquals(MarketState.COMPLETED_CONFIRMED,codec.decodeFromString<MarketOffer>(completed.payload).state)
            prefs.saveMarketConsent(ContributionConsent(false,null));db.marketQueue().clear(owner)
            outbox.offer(evaluation,schedule=false);assertTrue(db.marketQueue().batch(owner).isEmpty())
            outbox.offer(evaluation.copy(offer=offer.copy(simulated=true)),schedule=false);assertTrue(db.marketQueue().batch(owner).isEmpty())
        }finally{db.close();prefs.bindAccount("instrumentation-driver",false)}
    }
}
