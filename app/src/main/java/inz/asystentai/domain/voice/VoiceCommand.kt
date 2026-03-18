package inz.asystentai.domain.voice


sealed class VoiceCommand {
    data object Send : VoiceCommand()

    data class SetMode(val mode: String) : VoiceCommand() // "zwięzły", "opisowy", "szczegółowy", "szukaj"
    data class Search(val term: String) : VoiceCommand()

    data object EnableNotifications : VoiceCommand()
    data object EnableReading : VoiceCommand()

    data object ReadMessage : VoiceCommand()
    data class SetFrequencySeconds(val seconds: Int) : VoiceCommand()
    data object DisableFrequency : VoiceCommand()

    data object CheckMode : VoiceCommand()
    data object ListOptions : VoiceCommand()

    data object Unknown : VoiceCommand()
}