package app.pequenos.passos.android.ui.mydata

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.SinkException
import app.pequenos.passos.android.data.remote.code
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DataRequestError { RATE_LIMITED, EXPIRED, NETWORK, SESSION_EXPIRED, SAVE_FAILED, GENERIC }

/** Confirmações positivas, para a tela explicar o que acontece a seguir. */
enum class DataRequestNotice { REQUESTED, STILL_PENDING, SAVED }

data class DataRequestUiState(
    /** Lendo a solicitação guardada: a tela ainda não sabe se oferece "Solicitar". */
    val loading: Boolean = true,
    val request: DataRequestInfo? = null,
    val busy: Boolean = false,
    val error: DataRequestError? = null,
    val notice: DataRequestNotice? = null,
)

/**
 * Meus dados (LGPD): solicitar, acompanhar e salvar o arquivo. A API aceita um pedido a cada 24 horas e não lista os
 * anteriores; por isso a última solicitação fica guardada no aparelho (um pedido perdido só poderia ser refeito no
 * dia seguinte).
 */
class DataRequestViewModel(
    private val gateway: DataRequestGateway,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _state = MutableStateFlow(DataRequestUiState())
    val state: StateFlow<DataRequestUiState> = _state

    init {
        viewModelScope.launch {
            val stored = try {
                gateway.stored()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val current = stored?.takeUnless { it.expiresAt != null && !it.expiresAt.isAfter(now()) }
            if (stored != null && current == null) runCatching { gateway.forget() }
            _state.update { it.copy(loading = false, request = current) }
            if (current?.status == DataRequestStatus.PENDING) check()
        }
    }

    fun ask() {
        if (_state.value.busy || _state.value.loading) return
        run(onError = { }) {
            val info = gateway.request()
            _state.update { it.copy(request = info, notice = DataRequestNotice.REQUESTED) }
        }
    }

    fun check() {
        val id = _state.value.request?.id ?: return
        if (_state.value.busy) return
        run(onError = { }) { refresh(id) }
    }

    /**
     * Baixa o arquivo para o destino escolhido pela pessoa. [discard] apaga o destino se algo falhar, para não deixar
     * um arquivo vazio ou incompleto.
     */
    fun save(open: () -> OutputStream?, discard: () -> Unit) {
        val request = _state.value.request ?: return
        if (_state.value.busy || request.status != DataRequestStatus.READY) return
        run(onError = { discard() }) {
            gateway.download(request.id, open)
            _state.update { it.copy(notice = DataRequestNotice.SAVED) }
        }
    }

    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }

    private suspend fun refresh(id: String) {
        val info = gateway.status(id)
        _state.update {
            it.copy(request = info, notice = if (info.status == DataRequestStatus.PENDING) DataRequestNotice.STILL_PENDING else null)
        }
    }

    private fun run(onError: () -> Unit, block: suspend () -> Unit) {
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(busy = false) }
            } catch (e: CancellationException) {
                // Tela fechada no meio do download: o arquivo incompleto não fica no destino.
                runCatching { onError() }
                throw e
            } catch (e: Exception) {
                onError()
                fail(e)
            }
        }
    }

    private suspend fun fail(e: Exception) {
        val code = (e as? ApiError.Http)?.code
        val request = _state.value.request
        // O download foi recusado porque o arquivo ainda não estava pronto ou o preparo falhou: o estado guardado mudou.
        if (request != null && (code == ApiCodes.DATA_EXPORT_NOT_READY || code == ApiCodes.DATA_EXPORT_FAILED)) {
            val failed = code == ApiCodes.DATA_EXPORT_FAILED
            val updated = request.copy(status = if (failed) DataRequestStatus.FAILED else DataRequestStatus.PENDING)
            runCatching { gateway.remember(updated) }
            _state.update { it.copy(busy = false, request = updated, notice = if (failed) null else DataRequestNotice.STILL_PENDING) }
            return
        }
        val error = errorOf(e)
        if (error == DataRequestError.EXPIRED) runCatching { gateway.forget() }
        _state.update { it.copy(busy = false, error = error, request = if (error == DataRequestError.EXPIRED) null else it.request) }
    }

    private fun errorOf(e: Exception): DataRequestError = when (e) {
        is SinkException -> DataRequestError.SAVE_FAILED
        is ApiError.Network -> DataRequestError.NETWORK
        is ApiError.SessionExpired -> DataRequestError.SESSION_EXPIRED
        is ApiError.Http -> when (e.code) {
            ApiCodes.DATA_EXPORT_RATE_LIMITED -> DataRequestError.RATE_LIMITED
            ApiCodes.DATA_EXPORT_EXPIRED, ApiCodes.DATA_EXPORT_NOT_FOUND -> DataRequestError.EXPIRED
            else -> DataRequestError.GENERIC
        }
        else -> DataRequestError.GENERIC
    }
}
