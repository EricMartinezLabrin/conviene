package com.fadetechs.conviene.data

import org.junit.Assert.*
import org.junit.Test

class AccountInboxTest {
    @Test fun redeliveryPreservesContentReadStateAndReceiptOrder() {
        val original=InboxMessage("first","Original","Mensaje",1,read=true)
        val newer=InboxMessage("second","Nuevo","Aviso",2)
        val inbox=listOf(newer,original)
        assertEquals(inbox,inbox.receive(original.copy(title="Duplicado",receivedAt=3,read=false)))
    }
    @Test fun retainsTheLatestHundredMessages() {
        val inbox=(1..100).map {InboxMessage("$it","Aviso","Mensaje",it.toLong())}
        val newest=InboxMessage("new","Nuevo","Mensaje",101)
        val result=inbox.receive(newest)
        assertEquals(100,result.size)
        assertEquals(newest,result.first())
        assertFalse(result.any {it.id=="100"})
    }
}
