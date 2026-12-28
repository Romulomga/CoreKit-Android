# CoreKit-Android

Base não visual dos apps Android do Rômulo: as peças que evitam os bugs que se repetem de app para app (gravação em
dobro no toque duplo, formulário perdido na morte do processo, evento contado duas vezes, tela empilhada duas vezes,
Pro que nasce `false`). O par visual é o [DSKit-Android](https://github.com/Romulomga/DSKit-Android); o gêmeo por
conceito é o [CoreKit iOS](https://github.com/Romulomga/CoreKit): quando o problema existe nas duas plataformas, a peça
tem o mesmo nome e a mesma regra nas duas.

## Módulos

- `core`: Kotlin puro. `SingleFlight`, `DeepLinkInbox` (o link de fora espera até o app poder mostrar e sai uma
  vez), os blocos de cache de dado do servidor (`KeyedResource`, `PagedResource`,
  `SessionCache`, `SessionCaches`), `Entitlement`, `AppDispatchers`, `stateInScreen`, `GeneratedFiles`,
  `SystemZoneClock`.
- `compose`: Android + Compose. `Navigator`/`NavigationState` (Navigation 3; `Navigator.open` com `NavigableKey` leva
  uma chave à aba dona dela; `Navigator.close` fecha a tela que gravou, e não a que estiver à frente),
  `rememberTabSelection` (tocar na aba aberta volta à raiz, e um formulário com algo digitado pergunta antes), `ReceiveDeepLinks`, `NavigationDiagnostics` + `ReportVisibleRoute` (a tela à vista
  para o analytics e o crash reporter, sem relato em dobro ao girar), `SavedDraft`, `processScoped`, `TrackOnce`,
  `LaunchedOnce` (a carga inicial da tela roda uma vez por entrada na pilha, e de novo só se foi cancelada),
  `TrackAppearance`, `ObserveEvents`.
- `testing`: `MainDispatcherRule`, `FakeEntitlement`, `ArchitectureCheck` (o teste que lê os `.kt` do app e barra o
  desvio de arquitetura, gêmeo do CoreKit iOS), `RecordingAnalyticsSink` (o destino que grava, com as propriedades
  tipadas e os perfis; gêmeo do `RecordingAnalyticsClient` do iOS).
- `billing`: Play Billing. `ProStore` (o direito ao Pro com o último valor confirmado guardado e o estado "ainda não
  sei"; `force(kind)` para os builds de teste), `ProProduct.chargedAtPurchaseCents` (o que a compra cobra na hora),
  `PlayBillingGateway`, `FakeBillingGateway`.
- `mixpanel`: `MixpanelMonitoring.start` e `MixpanelAnalyticsSink` (gêmeo do `CoreKitMixpanel` do iOS), atrás da
  chave do usuário; junto do Firebase, num `CompositeAnalyticsSink`. Super properties e `people.set` com o tipo de cada
  valor; o formato do evento de tela é do app (`MixpanelScreenEvent`).
- `firebase`: `FirebaseMonitoring.start` e `FirebaseAnalyticsSink` (Analytics + Crashlytics atrás do `AnalyticsSink` do
  `core`, com a coleta desligada fora do build de loja e no Firebase Test Lab), `FirebaseMonitoring.isDebugViewEnabled`,
  `FirebaseMonitoring.isTestLab`. Grava a propriedade de usuário `distribution` (`Distribution`, do `core`: `play_store`,
  `other_store` ou `sideload`) e desliga o `screen_view` automático do Firebase no manifesto do módulo.
- `review`: `StoreReview.request` (In-App Review); a trava de frequência `ReviewGate` fica no `core`.
- `database`: `KeepCorruptDatabaseFactory`, para o Room não deixar o Android apagar um banco corrompido.
- `network`: OkHttp, gêmeo do `CoreKitNetwork` do iOS. `AuthInterceptor` (token lido a cada request, no cabeçalho e
  com o prefixo que o app escolhe, pela `AuthPolicy` do app), `RetryInterceptor` com `RetryPolicy` (só leitura por
  padrão; `NO_RETRY` tira um GET), `ConnectivityInterceptor` + `AndroidNetworkMonitor` (nada sai sem rede; `OfflineNetworkMonitor` e
  `offlineWhen { flag }` para a flag de depuração `offline`),
  `redactedHttpLogging` + `UrlRedaction` (log sem credencial, sem query e sem os trechos de URL que o app marca como
  dado) e `ApiCaller` (o limite entre o transporte e o erro do app, com o logout central e o cancelamento intacto).
- `sync`: gêmeo do `CoreKitSync` do iOS. `SyncSubject`, `Outbox`/`PendingChange` (a fila, tabela do app no Room,
  gravada na mesma transação do registro), `SyncEngine` (as mesmas regras do iOS, com `status: StateFlow`) e `SyncWork`
  (agendamento no WorkManager, único por nome, só com rede, espera crescente; o Worker é do app e devolve
  `engine.runAsWork()`).
- `backup`: gêmeo do `CoreKitBackup` do iOS. O arquivo de backup, sem conhecer os dados do app: um zip comum com um
  `BackupManifest` (formato, versão, data), que uma plataforma grava e a outra lê. `BackupWriter` grava inteiro ou não
  grava, e diz que arquivo ficou de fora; `BackupReader` lê de uma cópia própria, confere tudo e separa "não é um backup",
  "é de uma versão mais nova" e "está danificado" (`BackupReadException`), inclusive num arquivo cortado no caminho;
  `BackupLimits` e `BackupFileName`. O que vai dentro, e como somar ao que já existe, é do app.
- `reminders`: gêmeo do `CoreKitReminders` do iOS. Notificações locais a partir de uma lista só: o app entrega todo
  lembrete que quer (`ReminderScheduler.replaceAll`), e nada do antigo sobra. Alarme não exato, sem permissão especial;
  refaz sozinho ao reiniciar, trocar a hora ou o fuso e atualizar o app. `ReminderPermission`, `ReminderTap` (o que a
  pessoa tocou) e `RecordingReminderScheduler` para os testes. O `Application` implementa o
  `ReminderConfiguration.Provider` (canais e ícone).

O `core` também traz `AnalyticsSink` (com `setUserId` para app com conta, `setCrashKey` e `addBreadcrumb` para o
relatório de falha, nunca e-mail, nome nem o que o usuário digitou; `setUserProperties` com o tipo guardado em
`AnalyticsValue` e `setUserProfile`, o perfil da pessoa no destino que tem um, cujo conteúdo é decisão do app), `UserSwitchSink` (a chave "Enviar estatísticas" e o erro sem mensagem), `PurchaseRevenue`, `CollectionPolicy` e `ReviewGate`.

Só no Android: `AppDispatchers`, `stateInScreen`, `GeneratedFiles`, `SystemZoneClock`, `SavedDraft`,
`processScoped`, `TrackOnce`, `ObserveEvents` (recriação da Activity e morte do processo não existem no iOS).

Só no CoreKit iOS (0.1.4): `AsyncStream.observing`, o fluxo de valores das telas (aqui o mesmo trabalho é o `Flow` do
Room mapeado para o estado da tela com `stateInScreen`), e `eventually` (aqui, `runTest` com o `MainDispatcherRule`).

## Uso num app

Como submódulo preso a uma tag, igual ao DSKit:

```sh
git submodule add https://github.com/Romulomga/CoreKit-Android.git
```

```kotlin
// settings.gradle.kts
includeBuild("CoreKit-Android")
```

```toml
# gradle/libs.versions.toml
corekit-core = { module = "com.github.Romulomga.CoreKit-Android:core", version.ref = "corekit" }
corekit-compose = { module = "com.github.Romulomga.CoreKit-Android:compose", version.ref = "corekit" }
corekit-testing = { module = "com.github.Romulomga.CoreKit-Android:testing", version.ref = "corekit" }
corekit-billing = { module = "com.github.Romulomga.CoreKit-Android:billing", version.ref = "corekit" }
corekit-database = { module = "com.github.Romulomga.CoreKit-Android:database", version.ref = "corekit" }
corekit-backup = { module = "com.github.Romulomga.CoreKit-Android:backup", version.ref = "corekit" }
corekit-reminders = { module = "com.github.Romulomga.CoreKit-Android:reminders", version.ref = "corekit" }
corekit-firebase = { module = "com.github.Romulomga.CoreKit-Android:firebase", version.ref = "corekit" }
corekit-review = { module = "com.github.Romulomga.CoreKit-Android:review", version.ref = "corekit" }
```

O estilo (ktlint) vem daqui, em vez de uma cópia do script em cada app:

```kotlin
// build.gradle.kts de cada módulo do app
apply(from = "$rootDir/CoreKit-Android/ktlint.gradle")
```

AGP e Kotlin do app precisam ser os mesmos do CoreKit (`gradle/libs.versions.toml`).

## Exemplos

Uma gravação por toque:

```kotlin
private val saving = SingleFlight()
val isSaving = saving.isRunning

fun save() {
    saving.launch(viewModelScope) { repository.save(form.value) }
}
```

Formulário que sobrevive à morte do processo:

```kotlin
class DoseViewModel(handle: SavedStateHandle) : ViewModel() {
    private val form = handle.draft("dose", DoseForm.serializer(), DoseForm())
    val state = form.flow

    fun setAmount(value: String) = form.update { it.copy(amount = value) }
    fun saved() = form.clear()
}
```

A carga inicial da tela, uma vez por entrada (de novo só se foi cancelada, ou depois da morte do processo):

```kotlin
LaunchedOnce(viewModel) { viewModel.load() }
```

O teste de arquitetura do app (a saída é "caminho:linha: regra: código"):

```kotlin
@Test
fun screensFollowTheArchitecture() {
    val root = File("src/main/kotlin")
    val entities = ArchitectureCheck.entityTypeNames(root).joinToString("|")
    check(entities.isNotEmpty())

    val rules = listOf(
        ArchitectureRule("no entity in screens", files = { it.endsWith("Screen.kt") }, forbidding = """\b($entities)\b""")
    )

    assertEquals(emptyList<String>(), ArchitectureCheck.violations(root, rules, forbiddenFolders = setOf("screens")))
}
```

Evento de tela uma vez por visita, e eventos de uso único só com a tela à vista:

```kotlin
TrackOnce("weight") { analytics.screen("weight") }

ObserveEvents(viewModel.events) { event -> snackbar.showSnackbar(event.message) }
```

O direito ao Pro, com as chaves e o analytics do app por fora:

```kotlin
val store = ProStore(
    gateway = PlayBillingGateway(context, appScope),
    plans = listOf(ProPlan("app.pro.yearly", ProPlanType.SUBSCRIPTION), ProPlan("app.pro.lifetime", ProPlanType.LIFETIME)),
    memory = dataStoreEntitlementMemory,
    observer = appBillingObserver
)

// Na abertura: a primeira tela espera o direito, em vez de desenhar o teaser para quem paga.
store.awaitResolved()

// Build de teste: o grátis numa conta que tem o vitalício.
store.force(EntitlementKind.NONE)
```

A receita da venda com o preço cobrado, não o de lista (zero quando a compra começa com teste grátis):

```kotlin
val plan = product.plan

sink.logPurchase(PurchaseRevenue(plan.productId, product.chargedAtPurchaseCents, product.currencyCode, itemName = plan.analyticsName))
```

Analytics que não coleta em debug, salvo com o DebugView ligado para o app
(`adb shell setprop debug.firebase.analytics.app <pacote>`; `.none.` desliga):

```kotlin
val collect = CollectionPolicy.shouldCollect(
    isDebugBuild = BuildConfig.DEBUG,
    debugOptIn = BuildConfig.DEBUG && FirebaseMonitoring.isDebugViewEnabled(context)
)
val sink = FirebaseMonitoring.start(context, collect, userEnabled = settings.analyticsEnabled)
// Ajustes: sink.setCollectionEnabled(enabled), e o app guarda a escolha
```

A tela à vista para o crash reporter e o analytics (uma vez na abertura, e na casca das abas):

```kotlin
NavigationDiagnostics.observe { route -> analytics.screen(route) }
val token = NavigationDiagnostics.addObserver { route -> crashReporter.navigation(route) }

ReportVisibleRoute(navigator) { key -> screenName(key) }
```

Deep link: a chave diz onde mora, o link espera até o app poder mostrar e abre uma vez:

```kotlin
@Serializable
data class ItemEditorKey(val id: String) : NavigableKey {
    override val tab: NavKey get() = ItemListKey
    override val replacesStack: Boolean get() = true
}

// DI: uma por app
@Provides @Singleton
fun links(session: SessionStore) = DeepLinkInbox(ItemLinks::keyFor).apply { holdLinks(until = session.isLoggedIn) }

// Activity: `if (savedInstanceState == null) intent.dataString?.let(links::open)` e o mesmo no `onNewIntent`

// Casca das abas
ReceiveDeepLinks(links) { key -> navigator.open(key) }
```

A flag `offline` dos builds de depuração:

```kotlin
@Provides @Singleton
fun networkMonitor(@ApplicationContext context: Context, options: LaunchOptions): NetworkMonitor =
    AndroidNetworkMonitor(context).offlineWhen { options.offline }
```

## Verificação

```sh
./gradlew assemble ktlint lintDebug :core:test :testing:test testDebugUnitTest
```
