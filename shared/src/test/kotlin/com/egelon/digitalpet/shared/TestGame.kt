package com.egelon.digitalpet.shared

import androidx.datastore.core.DataStore
import com.egelon.digitalpet.core.content.ContentLoader
import com.egelon.digitalpet.core.model.Now
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object TestGame {
    val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { it.resolve("content").isDirectory }
    val files: Map<String, String> = GameContent.read(root.resolve("content"))
    val game = GameContent(ContentLoader(files).load(), "en")
}

class MemoryStore<T>(start: T) : DataStore<T> {
    private val lock = Mutex()
    override val data = MutableStateFlow(start)

    override suspend fun updateData(transform: suspend (t: T) -> T): T = lock.withLock {
        transform(data.value).also { data.value = it }
    }
}

class TestClock(var time: Long) : PetClock {
    override val isSystem = true
    override fun now() = Now(time, 0)
    override fun systemTimeOf(epochMs: Long) = epochMs
    override fun reset() = Unit
}
