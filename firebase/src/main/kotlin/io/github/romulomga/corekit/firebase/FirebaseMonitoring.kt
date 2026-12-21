package io.github.romulomga.corekit.firebase

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.github.romulomga.corekit.analytics.AnalyticsSink
import io.github.romulomga.corekit.analytics.Distribution
import io.github.romulomga.corekit.analytics.NoopAnalyticsSink
import io.github.romulomga.corekit.analytics.PurchaseRevenue
import io.github.romulomga.corekit.analytics.UserSwitchSink

/** A partida do Firebase Analytics + Crashlytics com a regra de coleta num lugar só. */
public object FirebaseMonitoring {
    /**
     * O destino dos eventos para este processo. Sem `google-services.json` (o Firebase não iniciou) ou com [collect]
     * `false`, devolve o destino nulo e desliga a coleta dos dois SDKs: o manifesto pode desligá-la antes de o app
     * abrir, e isto vale para o resto do processo. Calcule [collect] com o `CollectionPolicy`.
     *
     * [userEnabled] é a chave "Enviar estatísticas" que o app guarda: desligada, nada sai do aparelho desde a abertura.
     * O destino devolvido é um `UserSwitchSink`: `setCollectionEnabled` liga e desliga os dois SDKs depois, e o erro
     * vai sem a mensagem.
     *
     * Num aparelho do Firebase Test Lab nada é coletado, a menos que [collectInTestLab] peça: o relatório de
     * pré-lançamento da Play roda o build de loja ali a cada versão enviada, e o robô dele virava usuário (um Pixel com
     * 75 toques no mesmo botão, um emulador com dezenas de falhas da loja de compras).
     *
     * Com a coleta ligada, [distributionProperty] (uma propriedade de usuário) diz de onde veio o APK (`Distribution`),
     * e vale de novo toda vez que a chave do usuário volta a ligar. `null` não manda.
     */
    public fun start(
        context: Context,
        collect: Boolean,
        userEnabled: Boolean = true,
        distributionProperty: String? = Distribution.DEFAULT_PROPERTY,
        collectInTestLab: Boolean = false
    ): AnalyticsSink {
        if (FirebaseApp.getApps(context).isEmpty()) return NoopAnalyticsSink

        val collects = collect && (collectInTestLab || !isTestLab(context))
        val analytics = FirebaseAnalytics.getInstance(context)
        val distribution = distributionProperty?.let { it to Distribution.fromInstaller(installer(context)) }
        val switchCollection = collectionSwitch(distribution, analytics::setUserProperty) { enabled ->
            analytics.setAnalyticsCollectionEnabled(enabled)
            FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = enabled
        }

        switchCollection(collects && userEnabled)

        return if (collects) UserSwitchSink(FirebaseAnalyticsSink(context), userEnabled, switchCollection) else NoopAnalyticsSink
    }

    /**
     * Se o DebugView do Firebase está ligado para este app: o `--analytics-debug` do iOS. Passe em
     * `CollectionPolicy.shouldCollect(debugOptIn = …)`, e um build de debug passa a coletar para conferir os eventos; o
     * Firebase manda o que vem em modo debug só para o DebugView, fora dos relatórios. É a chave que o Firebase já lê:
     * `adb shell setprop debug.firebase.analytics.app <pacote>`, e `.none.` no lugar do pacote para desligar. Vale a
     * partir da próxima abertura do app.
     */
    public fun isDebugViewEnabled(context: Context): Boolean = systemProperty(DEBUG_VIEW_PROPERTY) == context.packageName

    // Propriedade do sistema não tem leitura na API pública. Sem a classe ou o método, vale "desligado".
    @SuppressLint("PrivateApi")
    private fun systemProperty(name: String): String? = try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, name) as? String
    } catch (_: ReflectiveOperationException) {
        null
    }

    /** Se o app roda num aparelho do Firebase Test Lab (o relatório de pré-lançamento da Play usa o mesmo). */
    public fun isTestLab(context: Context): Boolean = Settings.System.getString(context.contentResolver, TEST_LAB_SETTING) == "true"

    /**
     * O pacote que instalou o app. O `InstallSourceInfo` só existe do Android 11 em diante; até o 10, a chamada antiga
     * devolve o mesmo instalador (sem ela, o app no Android 8 a 10 cairia ao ligar a coleta).
     */
    internal fun installer(context: Context): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private const val DEBUG_VIEW_PROPERTY = "debug.firebase.analytics.app"

    private const val TEST_LAB_SETTING = "firebase.test.lab"
}

/**
 * A chave de coleta dos SDKs, que ao ligar grava a [distribution]: dada antes, com a coleta desligada, a propriedade não
 * ficaria (o `UserSwitchSink` só reentrega o id).
 */
internal fun collectionSwitch(
    distribution: Pair<String, Distribution>?,
    setUserProperty: (String, String) -> Unit,
    switchSdks: (Boolean) -> Unit
): (Boolean) -> Unit = { enabled ->
    switchSdks(enabled)

    if (enabled) distribution?.let { (name, value) -> setUserProperty(name, value.value) }
}

/**
 * O único lugar que conhece o SDK do Firebase. Sem ID de publicidade: o app retira `AD_ID` e as permissões do
 * AdServices no manifesto.
 */
public class FirebaseAnalyticsSink(context: Context) : AnalyticsSink {
    private val analytics = FirebaseAnalytics.getInstance(context)

    override fun log(name: String, parameters: Map<String, Any>): Unit = analytics.logEvent(name, parameters.toBundle())

    override fun screen(name: String): Unit = analytics.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, screenViewParameters(name))

    override fun setUserProperty(name: String, value: String?): Unit = analytics.setUserProperty(name, value)

    override fun recordError(error: Throwable, context: String?) {
        val crashlytics = FirebaseCrashlytics.getInstance()

        context?.let(crashlytics::log)
        crashlytics.recordException(error)
    }

    override fun logPurchase(purchase: PurchaseRevenue): Unit =
        analytics.logEvent(FirebaseAnalytics.Event.PURCHASE, purchaseParameters(purchase))

    /** O Crashlytics não tem "esquecer": id vazio é o logout dele. */
    override fun setUserId(id: String?) {
        analytics.setUserId(id)
        FirebaseCrashlytics.getInstance().setUserId(id.orEmpty())
    }

    override fun setCrashKey(key: String, value: String): Unit = FirebaseCrashlytics.getInstance().setCustomKey(key, value)

    override fun addBreadcrumb(message: String): Unit = FirebaseCrashlytics.getInstance().log(message)
}

/**
 * O GA4 soma `value` como vem, então ele vai na moeda cheia, e descarta a receita sem `value` ou `currency`. O item leva
 * o próprio preço e a quantidade: sem eles, os relatórios por produto ficam sem receita. Igual ao motor do iOS.
 */
internal fun purchaseParameters(purchase: PurchaseRevenue): Bundle {
    val value = purchase.valueCents / CENTS_PER_UNIT
    val item = Bundle().apply {
        putString(FirebaseAnalytics.Param.ITEM_ID, purchase.itemId)
        putString(FirebaseAnalytics.Param.ITEM_NAME, purchase.itemName)
        putString(FirebaseAnalytics.Param.ITEM_CATEGORY, purchase.category)
        putDouble(FirebaseAnalytics.Param.PRICE, value)
        putString(FirebaseAnalytics.Param.CURRENCY, purchase.currency)
        putLong(FirebaseAnalytics.Param.QUANTITY, 1)
    }

    return Bundle().apply {
        putDouble(FirebaseAnalytics.Param.VALUE, value)
        putString(FirebaseAnalytics.Param.CURRENCY, purchase.currency)
        putParcelableArray(FirebaseAnalytics.Param.ITEMS, arrayOf(item))
        purchase.transactionId?.let { putString(FirebaseAnalytics.Param.TRANSACTION_ID, it) }
    }
}

private const val CENTS_PER_UNIT = 100.0

/**
 * O nome vai também como classe. O relatório de telas do GA4 agrupa por título e classe, e sem a classe o Firebase
 * deixa a da Activity (ou "(not set)"): num app Compose de uma Activity só, toda tela cairia na mesma linha, e o iOS, que
 * manda o nome nos dois, deixaria de ser comparável.
 */
internal fun screenViewParameters(name: String): Bundle = Bundle().apply {
    putString(FirebaseAnalytics.Param.SCREEN_NAME, name)
    putString(FirebaseAnalytics.Param.SCREEN_CLASS, name)
}

/**
 * Número vai como número (o GA4 soma e faz média); o resto vira texto. Booleano vira `"true"`/`"false"`: uma dimensão
 * do GA4 só lê o slot de texto.
 */
internal fun Map<String, Any>.toBundle(): Bundle = Bundle().also { bundle ->
    forEach { (key, value) ->
        when (value) {
            is Int -> bundle.putLong(key, value.toLong())
            is Long -> bundle.putLong(key, value)
            is Float -> bundle.putDouble(key, value.toDouble())
            is Double -> bundle.putDouble(key, value)
            else -> bundle.putString(key, value.toString())
        }
    }
}
