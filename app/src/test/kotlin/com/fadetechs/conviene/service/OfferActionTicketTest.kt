package com.fadetechs.conviene.service

import com.fadetechs.conviene.core.*
import kotlin.test.*

class OfferActionTicketTest {
    private fun evaluation(platform:Platform=Platform.DIDI,level:Level=Level.HIGH,simulated:Boolean=false) = Evaluation(
        Offer(id="one",platform=platform,country=Country.MX,fare=decimal("100"),pickupKm=1.0,tripKm=9.0,pickupMinutes=2.0,tripMinutes=18.0,simulated=simulated),DriverConfig(),level)

    @Test fun onlyTheCorrectTokenAndOwnerCanConsumeAnOfferExactlyOnce() {
        val value=evaluation();val ticket=OfferActionTicket(value,"owner",1000)
        assertFalse(ticket.consume("forged","owner",listOf(value),999))
        assertFalse(ticket.consume(ticket.token,"another-owner",listOf(value),999))
        assertTrue(ticket.consume(ticket.token,"owner",listOf(value),999))
        assertFalse(ticket.consume(ticket.token,"owner",listOf(value),999))
    }
    @Test fun expiredRemovedChangedAndAmbiguousOffersCannotBeAccepted() {
        val value=evaluation()
        for(visible in listOf(emptyList(),listOf(value.copy(offer=value.offer.copy(fare=decimal("101")))),listOf(value,value))) {
            val ticket=OfferActionTicket(value,"owner",1000)
            assertFalse(ticket.consume(ticket.token,"owner",visible,999))
        }
        val expired=OfferActionTicket(value,"owner",1000)
        assertFalse(expired.consume(expired.token,"owner",listOf(value),1000))
    }
    @Test fun simulationsOtherPlatformsAndUnknownVerdictsAreNeverActionable() {
        for(value in listOf(evaluation(simulated=true),evaluation(platform=Platform.UBER),evaluation(platform=Platform.INDRIVE),evaluation(level=Level.UNKNOWN))) {
            val ticket=OfferActionTicket(value,"owner",1000)
            assertFalse(ticket.consume(ticket.token,"owner",listOf(value),0))
        }
    }
    @Test fun repliesRequireAnExplicitAcceptCommand() {
        for(text in listOf("aceptar"," ACEPTAR VIAJE ","aceptar oferta")) assertTrue(isAcceptReply(text))
        for(text in listOf(null,"sí","no aceptar","rechazar","aceptar viaje mañana","","ok")) assertFalse(isAcceptReply(text))
    }
    @Test fun acceptanceLabelsDoNotMatchCounteroffersOrDifferentFares() {
        val offer=evaluation().offer
        for(text in listOf("Aceptar","Aceptar $100.00","ACEPTAR MX$100")) assertTrue(isDidiAcceptLabel(text,offer),text)
        for(text in listOf("Aceptar $120","Ofertar $100","Confirmar","Aceptar y cobrar","No aceptar")) assertFalse(isDidiAcceptLabel(text,offer),text)
    }
    @Test fun summaryUsesOfferedPaymentAndPreservesMissingTime() {
        val value=evaluation()
        val text=offerNotificationText(value)
        assertTrue(text.contains("100.00 MXN"));assertTrue(text.contains("10.00/km"));assertTrue(text.contains("300.00/h"))
        assertTrue(text.contains("10.0 km"))
        assertTrue(text.contains("Tiempo total: 20 min"))
        assertEquals(4, text.count { it == '·' })
        val inDrive=value.copy(offer=value.offer.copy(platform=Platform.INDRIVE,pickupMinutes=null,tripMinutes=null))
        assertTrue(offerNotificationText(inDrive).contains("Sin datos/h"))
        assertFalse(offerNotificationText(inDrive).contains("300.00/h"))
        assertTrue(offerNotificationText(inDrive).contains("Tiempo total: Sin datos"))
        for (offer in listOf(value.offer.copy(pickupMinutes = null), value.offer.copy(tripMinutes = null),
            value.offer.copy(tripMinutes = Double.NaN))) {
            assertTrue(offerNotificationText(value.copy(offer = offer)).contains("Tiempo total: Sin datos"))
        }
    }
    @Test fun liveMatchingSelectsTheRequestedCardAndRejectsIdenticalAmbiguousCards() {
        val value=evaluation();val ticket=OfferActionTicket(value,"owner",1000)
        val requested=ScreenOffer(value.offer,ScreenBounds(0,300,500,600))
        val other=ScreenOffer(value.offer.copy(id="two",fare=decimal("200")),ScreenBounds(0,0,500,290))
        assertEquals(requested,matchingOfferForAction(ticket,listOf(other,requested)))
        assertNull(matchingOfferForAction(ticket,listOf(other)))
        assertNull(matchingOfferForAction(ticket,listOf(requested,requested.copy(offer=value.offer.copy(id="duplicate")))))
    }
}
