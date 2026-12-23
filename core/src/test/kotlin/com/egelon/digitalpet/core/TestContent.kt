package com.egelon.digitalpet.core

import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.ContentLoader
import com.egelon.digitalpet.core.engine.PetSimulation
import java.io.File

object TestContent {
    val files: Map<String, String> by lazy {
        val root = File(System.getProperty("content.dir"))
        root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
    }
    val content: Content by lazy { ContentLoader(files).load() }
    val simulation: PetSimulation by lazy { PetSimulation(content) }
}
