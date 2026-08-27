package com.waylens.ai.voice

import java.util.Locale

/**
 * VoiceCommandParser — parses raw spoken utterances into actionable VoiceCommands.
 *
 * Milestone 11: Hands-Free Voice Commands.
 */
object VoiceCommandParser {

    private val DESCRIBE_KEYWORDS = setOf(
        "describe", "surroundings", "what do you see", "look around",
        "what's around", "whats around", "view", "scene", "objects"
    )

    private val READ_KEYWORDS = setOf(
        "read", "read text", "scan text", "ocr", "words",
        "read this", "read sign", "what does it say"
    )

    private val REPEAT_KEYWORDS = setOf(
        "repeat", "say again", "repeat last", "again", "pardon"
    )

    private val STOP_KEYWORDS = setOf(
        "stop", "quiet", "shut up", "silence", "cancel", "pause", "halt"
    )

    private val CHECK_PATH_KEYWORDS = setOf(
        "is the path clear", "is path clear", "path clear", "which way",
        "which way should i go", "where should i go", "where can i walk",
        "path status", "is it clear", "is it safe to walk", "safe path", "check path", "path"
    )

    private val FIND_PREFIXES = listOf(
        "find ", "where is the ", "where is a ", "where is ", "where's the ",
        "where's a ", "where's ", "locate ", "search for ", "search "
    )

    /**
     * Parses a spoken utterance string into a strongly-typed VoiceCommand.
     */
    fun parse(rawText: String): VoiceCommand {
        val cleaned = rawText.lowercase(Locale.ROOT).trim()

        if (cleaned.isBlank()) {
            return VoiceCommand.Unknown("")
        }

        // 1. Check STOP
        if (STOP_KEYWORDS.any { cleaned == it || cleaned.startsWith("$it ") }) {
            return VoiceCommand.StopAudio
        }

        // 2. Check REPEAT
        if (REPEAT_KEYWORDS.any { cleaned == it || cleaned.startsWith("$it ") }) {
            return VoiceCommand.RepeatLast
        }

        // 3. Check READ TEXT
        if (READ_KEYWORDS.any { cleaned == it || cleaned.contains(it) }) {
            return VoiceCommand.ReadText
        }

        // 4. Check SAFE PATH (Milestone 12)
        if (CHECK_PATH_KEYWORDS.any { cleaned == it || cleaned.contains(it) }) {
            return VoiceCommand.CheckPath
        }

        // 5. Check FIND OBJECT (e.g. "where is the bottle", "find chair")
        for (prefix in FIND_PREFIXES) {
            if (cleaned.startsWith(prefix)) {
                val target = cleaned.removePrefix(prefix).trim().removeSuffix("?").trim()
                if (target.isNotBlank()) {
                    return VoiceCommand.FindObject(target)
                }
            }
        }

        // 6. Check DESCRIBE SCENE
        if (DESCRIBE_KEYWORDS.any { cleaned == it || cleaned.contains(it) }) {
            return VoiceCommand.DescribeScene
        }

        return VoiceCommand.Unknown(rawText)
    }
}
