package ai.frankenai.nativeapp.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NavigationCommand {
    data class Command(val route: String, val voiceInput: String? = null)

    private val _command = MutableStateFlow<Command?>(null)
    val command: StateFlow<Command?> = _command.asStateFlow()

    fun send(route: String, voiceInput: String? = null) {
        _command.value = Command(route, voiceInput)
    }

    fun consume() {
        _command.value = null
    }
}
