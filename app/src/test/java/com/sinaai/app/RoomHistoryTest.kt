package com.sinaai.app

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sinaai.app.data.*
import com.sinaai.app.domain.Message
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomHistoryTest {
    private fun open() = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Application>(),
        ChatDatabase::class.java, "test.db").build()

    @Test fun survivesReopenAndDeletes() = runBlocking {
        val messages = listOf(Message(0, true, "q"), Message(1, false, "a"))
        open().let { RoomHistory(it).save("c", messages); it.close() }
        val db = open()
        assertEquals(messages, RoomHistory(db).load("c"))
        RoomHistory(db).delete("c")
        assertEquals(emptyList<Message>(), RoomHistory(db).load("c"))
        db.close()
    }
}
