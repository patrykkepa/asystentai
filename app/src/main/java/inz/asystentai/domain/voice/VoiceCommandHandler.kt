package inz.asystentai.domain.voice

class VoiceCommandHandler {

    fun parse(rawText: String): VoiceCommand {
        val text = rawText.trim().lowercase()

        return when {
            text.contains("asystent wyślij") || text.contains("asystent wyslij") -> VoiceCommand.Send

            text.contains("tryb zwięzły") || text.contains("tryb zwiezly") -> VoiceCommand.SetMode("zwięzły")
            text.contains("tryb opisowy") -> VoiceCommand.SetMode("opisowy")
            text.contains("tryb szczegółowy") || text.contains("tryb szczegolowy") -> VoiceCommand.SetMode("szczegółowy")
            text.contains("tryb szukaj") -> VoiceCommand.SetMode("szukaj")

            // "szukaj <coś>"
            text.startsWith("szukaj ") -> {
                val term = text.removePrefix("szukaj ").trim()
                if (term.isNotBlank()) VoiceCommand.Search(term) else VoiceCommand.Unknown
            }
            text.contains("szukaj ") -> { // np. "asystent szukaj kluczy"
                val term = text.substringAfter("szukaj ").trim()
                if (term.isNotBlank()) VoiceCommand.Search(term) else VoiceCommand.Unknown
            }

            text.contains("włącz powiadomienia") || text.contains("wlacz powiadomienia") -> VoiceCommand.EnableNotifications
            text.contains("włącz odczyt") || text.contains("wlacz odczyt") -> VoiceCommand.EnableReading

            text.contains("odczytaj wiadomość") || text.contains("odczytaj wiadomosc") -> VoiceCommand.ReadMessage

            text.contains("wyłącz częstotliwość") || text.contains("wylacz czestotliwosc") -> VoiceCommand.DisableFrequency

            text.contains("ustaw częstotliwość na") || text.contains("ustaw czestotliwosc na") -> {
                val seconds = extractFirstInt(text)
                if (seconds != null && seconds > 0) VoiceCommand.SetFrequencySeconds(seconds)
                else VoiceCommand.Unknown
            }

            text.contains("sprawdź tryb") || text.contains("sprawdz tryb") -> VoiceCommand.CheckMode
            text.contains("wymień opcje") || text.contains("wymien opcje") -> VoiceCommand.ListOptions

            else -> VoiceCommand.Unknown
        }
    }

    private fun extractFirstInt(text: String): Int? {
        val digits = text.filter { it.isDigit() }
        return digits.toIntOrNull()
    }
}