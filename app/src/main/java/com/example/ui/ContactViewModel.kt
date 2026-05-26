package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.api.CommandCommander
import com.example.api.CommandResult
import com.example.data.AppDatabase
import com.example.data.Contact
import com.example.data.ContactRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class UiEvent {
    data class CallNumber(val number: String, val useDirectCall: Boolean = true) : UiEvent()
    data class ShowToast(val message: String) : UiEvent()
}

class ContactViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: ContactRepository

    init {
        val database = AppDatabase.getDatabase(application)
        repository = ContactRepository(database.contactDao)
    }

    // Search query state
    val searchUiQuery = MutableStateFlow("")

    // Reactive list of contacts with real-time search support
    val contactsList: StateFlow<List<Contact>> = searchUiQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                repository.allContacts
            } else {
                repository.search(query)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // UI interactive states
    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _commandInput = MutableStateFlow("")
    val commandInput: StateFlow<String> = _commandInput.asStateFlow()

    private val _lastResult = MutableStateFlow<CommandResult?>(null)
    val lastResult: StateFlow<CommandResult?> = _lastResult.asStateFlow()

    private val _isAiPowered = MutableStateFlow(false)
    val isAiPowered: StateFlow<Boolean> = _isAiPowered.asStateFlow()

    // Shared Flow for single events like launching CALL intent or snackbars
    private val _events = MutableSharedFlow<UiEvent>()
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    fun updateCommandInput(input: String) {
        _commandInput.value = input
    }

    fun clearCommandLogs() {
        _lastResult.value = null
    }

    /**
     * Executes contact modification or quick calling commands.
     */
    fun processCommand(commandText: String) {
        if (commandText.isBlank()) return

        viewModelScope.launch {
            _isProcessing.value = true
            try {
                _commandInput.value = "" // Clear input once submitted
                val (parsedResult, isOnline) = CommandCommander.parseCommand(commandText)
                _isAiPowered.value = isOnline
                _lastResult.value = parsedResult

                executeParsedAction(parsedResult)
            } catch (e: Exception) {
                _isAiPowered.value = false
                val errorResult = CommandResult(
                    action = "UNKNOWN",
                    feedbackMessage = "Error running command: ${e.localizedMessage ?: "Please try again."}"
                )
                _lastResult.value = errorResult
            } finally {
                _isProcessing.value = false
            }
        }
    }

    private suspend fun executeParsedAction(result: CommandResult) {
        when (result.action) {
            "ADD" -> {
                val name = result.contactName
                val number = result.phoneNumber
                if (name.isNullOrBlank() || number.isNullOrBlank()) {
                    _lastResult.value = result.copy(
                        feedbackMessage = "Failed to add. Both contact name and phone number are required!"
                    )
                    return
                }
                repository.insert(Contact(name = name, phoneNumber = number))
                _events.emit(UiEvent.ShowToast("Registered contact: $name ($number)"))
            }
            "CALL" -> {
                val name = result.contactName
                val number = result.phoneNumber

                if (!number.isNullOrBlank()) {
                    // Direct number call
                    _events.emit(UiEvent.CallNumber(number))
                } else if (!name.isNullOrBlank()) {
                    // Name lookup
                    val contact = repository.getByName(name)
                    if (contact != null) {
                        _events.emit(UiEvent.CallNumber(contact.phoneNumber))
                    } else {
                        _lastResult.value = result.copy(
                            feedbackMessage = "Could not find a registered contact named '$name'. Add them first with 'Add $name [number]'."
                        )
                    }
                } else {
                    _lastResult.value = result.copy(
                        feedbackMessage = "Call command didn't contain a phone number or a contact name."
                    )
                }
            }
            "DELETE" -> {
                val name = result.contactName
                if (name.isNullOrBlank()) {
                    _lastResult.value = result.copy(
                        feedbackMessage = "Delete instruction didn't specify who should be removed."
                    )
                    return
                }

                val contact = repository.getByName(name)
                if (contact != null) {
                    repository.delete(contact)
                    _events.emit(UiEvent.ShowToast("Deleted contact: $name"))
                } else {
                    _lastResult.value = result.copy(
                        feedbackMessage = "Contact '$name' not found in database to delete."
                    )
                }
            }
            else -> {
                // UNKNOWN or failed fallback advice
            }
        }
    }

    /**
     * Quick utility additions via direct form
     */
    fun addContactDirect(name: String, number: String) {
        if (name.isBlank() || number.isBlank()) return
        viewModelScope.launch {
            repository.insert(Contact(name = name.trim(), phoneNumber = number.trim()))
            _events.emit(UiEvent.ShowToast("Registered contact: $name"))
        }
    }

    fun deleteContactDirect(contact: Contact) {
        viewModelScope.launch {
            repository.delete(contact)
            _events.emit(UiEvent.ShowToast("Deleted: ${contact.name}"))
        }
    }

    fun makeCallDirect(number: String) {
        viewModelScope.launch {
            _events.emit(UiEvent.CallNumber(number))
        }
    }
}
