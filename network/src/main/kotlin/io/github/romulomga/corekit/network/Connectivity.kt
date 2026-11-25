package io.github.romulomga.corekit.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import okhttp3.Interceptor
import okhttp3.Response

/** Há rede agora, e quando ela volta: a tela de leitura que falhou offline tenta de novo sozinha. */
public interface NetworkMonitor {
    public fun isOnline(): Boolean

    public val isOnlineUpdates: Flow<Boolean>
}

/** O [NetworkMonitor] do aparelho. O app o cria uma vez (no Hilt, um `@Provides @Singleton`). */
public class AndroidNetworkMonitor(context: Context) : NetworkMonitor {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    override fun isOnline(): Boolean {
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false

        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override val isOnlineUpdates: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(isOnline())
            }
        }

        trySend(isOnline())
        connectivity.registerDefaultNetworkCallback(callback)

        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}

/**
 * Sem rede, sempre: a flag de depuração `offline` dos apps, para ver as telas de erro e a cópia guardada sem desligar
 * o Wi-Fi. O fluxo diz `false` uma vez e não termina: quem espera a rede voltar (`first { it }`) fica esperando, como
 * num aparelho sem rede, em vez de falhar com o fluxo vazio.
 */
public object OfflineNetworkMonitor : NetworkMonitor {
    override fun isOnline(): Boolean = false

    override val isOnlineUpdates: Flow<Boolean> = offlineForever()
}

/**
 * Este monitor enquanto [isOffline] for falso; sem rede quando ele for verdadeiro. A condição é lida a cada pergunta,
 * não na criação: o monitor é `@Singleton` e nasce na injeção da Activity, antes de ela ler a flag da intent no
 * `onCreate`, e uma escolha feita na criação nunca via a flag. Ligar a condição depois de alguém já seguir o fluxo só
 * vale na próxima mudança da rede do aparelho; a flag de depuração é lida na abertura, antes disso.
 */
public fun NetworkMonitor.offlineWhen(isOffline: () -> Boolean): NetworkMonitor {
    val device = this

    return object : NetworkMonitor {
        override fun isOnline(): Boolean = !isOffline() && device.isOnline()

        override val isOnlineUpdates: Flow<Boolean> = device.isOnlineUpdates.map { it && !isOffline() }.distinctUntilChanged()
    }
}

private fun offlineForever(): Flow<Boolean> = flow {
    emit(false)
    awaitCancellation()
}

/** Sem rede nenhuma: o request falha na hora, sem sair e sem esperar o backoff. */
public class OfflineException : IOException("Sem conexão com a internet")

/** Gêmeo do `ReachabilityInterceptor` do iOS: com o [monitor] offline, nada sai. */
public class ConnectivityInterceptor(private val monitor: NetworkMonitor) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (!monitor.isOnline()) throw OfflineException()

        return chain.proceed(chain.request())
    }
}
