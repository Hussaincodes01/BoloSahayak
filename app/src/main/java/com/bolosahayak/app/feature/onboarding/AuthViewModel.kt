package com.bolosahayak.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bolosahayak.app.data.model.OtpTicket
import com.bolosahayak.app.di.ServiceLocator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthBusy { None, Otp, Google, Guest, Verify, Resend }

data class AuthUiState(
    val phoneDigits: String = "",
    val code: String = "",
    val busy: AuthBusy = AuthBusy.None,
    val error: String? = null,
)

/** Login (01) + Verify OTP (02). */
class AuthViewModel : ViewModel() {
    private val auth = ServiceLocator.auth
    private val _ui = MutableStateFlow(AuthUiState())
    val ui = _ui.asStateFlow()

    fun onPhone(value: String) = _ui.update { it.copy(phoneDigits = value.filter(Char::isDigit).take(10), error = null) }

    fun onCode(value: String) = _ui.update { it.copy(code = value.filter(Char::isDigit).take(6), error = null) }

    val phoneValid get() = _ui.value.phoneDigits.length == 10 && _ui.value.phoneDigits.first() in '6'..'9'

    fun requestOtp(onSent: (OtpTicket) -> Unit) {
        if (!phoneValid) {
            _ui.update { it.copy(error = "Enter a valid 10-digit mobile number") }
            return
        }
        val d = _ui.value.phoneDigits
        run(AuthBusy.Otp) {
            auth.requestOtp("+91 ${d.substring(0, 5)} ${d.substring(5)}").onSuccess(onSent)
        }
    }

    fun resend(ticket: OtpTicket, onSent: (OtpTicket) -> Unit) = run(AuthBusy.Resend) {
        auth.requestOtp(ticket.phone).onSuccess(onSent)
    }

    fun verify(ticket: OtpTicket, onDone: () -> Unit) {
        if (_ui.value.code.length < 6) {
            _ui.update { it.copy(error = "Enter all 6 digits") }
            return
        }
        run(AuthBusy.Verify) { auth.verifyOtp(ticket, _ui.value.code).onSuccess { onDone() } }
    }

    fun google(onDone: () -> Unit) = run(AuthBusy.Google) { auth.signInWithGoogle().onSuccess { onDone() } }

    fun guest(onDone: () -> Unit) = run(AuthBusy.Guest) { auth.continueAsGuest().onSuccess { onDone() } }

    private fun <T> run(kind: AuthBusy, block: suspend () -> Result<T>) {
        if (_ui.value.busy != AuthBusy.None) return
        _ui.update { it.copy(busy = kind, error = null) }
        viewModelScope.launch {
            val result = block()
            _ui.update { it.copy(busy = AuthBusy.None, error = result.exceptionOrNull()?.message) }
        }
    }
}
