package com.waylens.ai.voice

/**
 * Represents parsed user voice commands for hands-free assistive interaction.
 *
 * Milestone 11: Hands-Free Voice Commands & Targeted Query Assistant.
 */
sealed interface VoiceCommand {
    /** Announce entire scene and surroundings */
    data object DescribeScene : VoiceCommand

    /** Trigger on-demand OCR text extraction and speech */
    data object ReadText : VoiceCommand

    /** Target search for a specific physical object in the camera view */
    data class FindObject(val targetLabel: String) : VoiceCommand

    /** Check forward traversability and safe path recommendation (Milestone 12) */
    data object CheckPath : VoiceCommand

    /** Replay the last spoken utterance */
    data object RepeatLast : VoiceCommand

    /** Immediately cancel audio and speech */
    data object StopAudio : VoiceCommand

    /** Unrecognized utterance */
    data class Unknown(val rawUtterance: String) : VoiceCommand
}
