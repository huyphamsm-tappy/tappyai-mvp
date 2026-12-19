package com.tappyai.app.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.account.data.AccountRepository
import com.tappyai.core.network.NetworkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The name the empty chat greets by (iOS `ChatGreeting.givenName`): read from the same account profile Home's hero uses.
 * Anything other than a successful read with a usable name leaves it null, and the greeting is then said without a name.
 */
@HiltViewModel
class ChatGreetingViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
) : ViewModel() {

    private val _givenName = MutableStateFlow<String?>(null)
    val givenName: StateFlow<String?> = _givenName.asStateFlow()

    init {
        viewModelScope.launch {
            val result = accountRepository.getProfile()
            _givenName.value = (result as? NetworkResult.Success)?.data?.let { ChatGreeting.givenName(it.fullName) }
        }
    }
}
