package com.egelon.digitalpet.shared

import com.egelon.digitalpet.core.content.Content
import org.junit.Assert.assertEquals
import org.junit.Test

class TextKeysTest {
    private val used = listOf("shared", "wear", "mobile")
        .flatMap { TestGame.root.resolve("$it/src/main").walkTopDown().filter { file -> file.extension == "kt" } }
        .flatMap { file -> KEY.findAll(file.readText()).map { it.groupValues[1] } }
        .toSet()
    private val written = TestGame.game.content.strings.getValue(Content.ENGLISH).keys.filter { it.startsWith("ui:") }.toSet()

    @Test
    fun `every label the code uses has English text`() = assertEquals(emptySet<String>(), used - written)

    @Test
    fun `every label with English text is used`() = assertEquals(emptySet<String>(), written - used)

    private companion object {
        val KEY = Regex("\"(ui:[a-z-]+)\"")
    }
}
