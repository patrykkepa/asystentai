package inz.asystentai.ui


import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import inz.asystentai.domain.scheduler.FrequencyScheduler

class MainViewModelFactory(
    private val scheduler: FrequencyScheduler
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            return MainViewModel(scheduler) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}