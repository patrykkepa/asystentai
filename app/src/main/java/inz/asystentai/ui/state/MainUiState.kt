package inz.asystentai.ui.state


data class MainUiState(
    val sliderValue: Float = 0f,
    val selectedMode: String = "zwięzły",
    val searchTerm: String? = null,
    val isNotificationMode: Boolean = true,

    val responseText: String = "Odpowiedź Asystenta pojawi się tutaj.",
    val isLoading: Boolean = false,
    val errorMessage: String = "",

    val currentMessageIndex: Int = 0,
    val totalMessages: Int = 0
)