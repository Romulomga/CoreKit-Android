# Changelog

## 0.1.24 - 2026-12-28

- `compose`: `Navigator.close(key)`, para a tela que gravou fechar a si mesma. O `goBack` tira o que estiver à frente: quem
  salvava e trocava de aba antes de a gravação acabar perdia a tela da outra aba, e o formulário já salvo continuava aberto.
  Acréscimo: troque o `goBack` por ele no fim de uma gravação. Só do Android: no iPhone cada tela fecha a si mesma.
- `compose`: `rememberTabSelection(navigator)`, o toque da pessoa numa aba. Na que já está aberta, a tela de cima é ouvida
  pelo voltar do sistema antes de a pilha ir à raiz, e o formulário com algo digitado pergunta se é para descartar. Com o
  `popToRoot()` direto ele sumia calado. O `popToRoot()` não mudou, e continua para quando é o app que leva à raiz.
  Acréscimo: troque o `if (destino == aberta) popToRoot() else navigateToTopLevel(destino)` por ele. Só do Android: no iPhone
  o formulário é uma folha, que cobre as abas.

## 0.1.23 - 2026-12-26

Backup por arquivo e lembretes, que três apps tinham cada um o seu (decisão do dono, 26/12). Tudo é acréscimo; os apps que
já têm a própria versão mudam quando quiserem, cada um na sua sessão.

- `backup` (módulo novo): `BackupWriter`, `BackupReader`, `BackupManifest`, `BackupEntry`, `BackupLimits`,
  `BackupReadError`/`BackupReadException` e `BackupFileName`. Um zip comum, que o iOS lê e grava igual, com as fotos em
  arquivos (nos apps, base64 dentro de um JSON só). Gravado com nome provisório e renomeado inteiro; uma foto que falta não
  derruba o backup e volta na lista do que ficou de fora. O manifesto é a primeira entrada, sem compressão, para um arquivo
  cortado ainda dizer de quem era. A leitura confere soma, tamanho declarado, nomes e repetidos, o que o `ZipFile` não faz.
- `reminders` (módulo novo): `ReminderScheduler` (`replaceAll`, `permission`, `permissionAnswered`), `ReminderScheduling`,
  `Reminder`, `ReminderChannel`, `ReminderConfiguration`, `ReminderPermission`, `ReminderTap` e
  `RecordingReminderScheduler`. Alarme não exato para o próximo da lista; o manifesto do módulo traz o receptor e as
  permissões `RECEIVE_BOOT_COMPLETED` e `POST_NOTIFICATIONS`, nunca a de alarme exato.
- Gêmeos no CoreKit iOS 0.1.31. Só do Android: `permissionAnswered` (o pedido do sistema é da tela), os canais e o
  receptor. Só do iOS: o limite de 64 pendentes, `requestPermission()` e `ReminderTime` (aqui, `LocalDateTime`).

## 0.1.22 - 2026-12-21

- Os módulos Android (`billing`, `compose`, `database`, `firebase`, `mixpanel`, `network`, `review`, `sync`) passam do
  minSdk 30 para o 26, o mesmo do DSKit-Android. O Homer leva o app ao Android 8, e o merge do manifesto recusa uma
  biblioteca com mínimo maior que o do app. Nenhuma API pública mudou, e cada app continua com o próprio mínimo.
- `firebase`: o instalador da `Distribution` vem do `InstallSourceInfo` só do Android 11 em diante; até o 10, da
  chamada antiga, que devolve o mesmo pacote. Sem isso, ligar a coleta derrubaria o app no Android 8 a 10. Foi o único
  achado do lint de API (`NewApi`, `InlinedApi`) com o mínimo em 26 nos oito módulos.
- Só do Android.

## 0.1.21 - 2026-12-20

Três correções de rastreamento achadas na auditoria do GA4 do ReciboJa (20/12), onde o Android grava na mesma
propriedade do iOS.

- `firebase`: o relato automático de tela do Firebase fica desligado no manifesto do módulo
  (`google_analytics_automatic_screen_reporting_enabled = false`). Ligado, cada Activity (a `MainActivity`, a do Play
  Billing) gerava um `screen_view` sem nome: um quarto das telas do ReciboJa chegava como `(not set)`. A tela continua
  sendo relatada pelo app, com o nome dela. O app que quiser o automático troca com `tools:replace`. Gêmeo do
  `FirebaseAutomaticScreenReportingEnabled: false` do iOS.
- `firebase`: `FirebaseMonitoring.start(…, collectInTestLab = false)` não coleta num aparelho do Firebase Test Lab
  (`FirebaseMonitoring.isTestLab`). O relatório de pré-lançamento da Play roda o build de loja ali a cada versão
  enviada, e o robô virava usuário: um Pixel 6 com 75 toques em "restaurar backup", um emulador com dezenas de
  `products_load_failed`. Só do Android.
- `core` + `firebase`: `Distribution` (`play_store` | `other_store` | `sideload`, pelo instalador do APK) e
  `FirebaseMonitoring.start(…, distributionProperty = "distribution")`, que grava a propriedade de usuário toda vez
  que a coleta liga (com a chave do usuário desligada, espera ela ligar). O APK instalado à mão (o celular de quem
  testa, um agente) deixa de se misturar à base. `null` não manda. Gêmeo do `Distribution` do CoreKit iOS 0.1.30: o
  nome da propriedade é o mesmo; os valores são os de cada loja (a faixa de teste interna da Play instala pelo mesmo
  instalador da produção, então não há o `testflight` do iOS).

## 0.1.20 - 2026-12-04

- `mixpanel`: `startWithReplay(…, maskAllText)`. O padrão (`true`) é a máscara do SDK, que cobre todo texto: no Homer
  o vídeo do cadastro só mostrava blocos, sem dizer a tela nem o campo (conferido no aparelho, 04/12). Com `false`, o
  texto fixo aparece e só imagem e WebView ficam cobertas; o app esconde todo dado da pessoa com
  `sessionReplaySensitive`. Nada muda para quem não passa o parâmetro.
- Gêmeo no iOS: o mesmo parâmetro (`autoMaskedViews` sem `.text`).

## 0.1.19 - 2026-12-04

Gravação de sessão do Mixpanel, aprovada pelo dono em 04/12 para o cadastro do Homer. Tudo é acréscimo: o
`MixpanelMonitoring.start` de antes não muda.

- `core`: `SessionRecorder` (`start`, `stop`) e `NoopSessionRecorder`. O app diz quando um trecho merece ser assistido;
  telas nunca veem o SDK.
- `mixpanel`: `MixpanelMonitoring.startWithReplay(…, replayOverMobileData)` devolve `MixpanelSetup` (o destino e o
  gravador). A gravação nunca começa sozinha (`recordingSessionsPercent = 0`), segue a política e a chave do usuário
  (desligada, nada grava; desligar no meio para) e a identidade do destino (o `identify` e o `reset` chegam a ela, que
  não acompanha o Mixpanel sozinha). `MixpanelAnalyticsSink` ganhou `onIdentityChange`, com padrão.
- `mixpanel`: `Modifier.sessionReplaySensitive()`, porque a máscara automática do SDK em Compose é limitada. O módulo
  passa a expor o Compose UI (`api`). Dependência nova: `mixpanel-android-session-replay` 1.7.0, que traz o AppCompat e
  o Material de Views.
- `testing`: `RecordingSessionRecorder`.
- Gêmeo no iOS: o mesmo `SessionRecorder` no CoreKit iOS, com o `MixpanelSessionReplay` do pacote SPM e o
  `.mpReplaySensitive(true)` do SwiftUI.

## 0.1.18 - 2026-11-25

Três lacunas aprovadas pelo dono em 25/11. Tudo é acréscimo: nada do que existia muda de comportamento.

- `compose`: `NavigationDiagnostics` (`observe`, `addObserver`, `removeObserver`, `report`), gêmeo do iOS com os mesmos
  nomes, e `ReportVisibleRoute(navigator) { key -> nome }`, que relata a tela no topo da aba aberta a partir da casca.
  Girar a tela não relata de novo (a última posição relatada fica no `ViewModelStoreOwner`); duas telas com o mesmo
  nome saem as duas (a comparação é pela posição: aba, profundidade, chave); depois da morte do processo a tela
  restaurada sai de novo, porque a tag do crash reporter é do processo. O nome é sempre do app: nunca o nome da classe
  (o R8 troca) nem o `toString()` da chave (leva ids).
- `core`: `DeepLinkInbox` (novo pacote `navigation`): recebe o link (`open(url)` com o parser do app, falso quando não é
  rota; `openRoute(rota)`), segura até `holdLinks(until)` dizer que pode, entrega uma vez (retirada atômica: duas
  cascas coletando durante a recriação abrem uma vez) e larga com `discardHeldLink()`. Um link mais novo toma o lugar
  do que espera.
- `compose`: `NavigableKey` (`tab`, `opensOnSelectedTab`, `presentation` com `NavigationType`, `replacesStack`, tudo
  com padrão), `Navigator.open(key)` (a aba dona, a aba aberta ou a de início; chave de aba volta à raiz, a do topo
  fica, `replacesStack` deixa raiz + ela; um painel no topo fecha antes, pelo `beforeRemove`) e
  `ReceiveDeepLinks(inbox) { … }`, que entrega com a casca à vista.
- `network`: `OfflineNetworkMonitor` (sempre sem rede; o fluxo diz `false` e não termina) e
  `NetworkMonitor.offlineWhen { flag }` (a condição é lida a cada pergunta, porque o monitor nasce na injeção, antes de
  a Activity ler a flag `offline`).
- Gêmeos no iOS: `NavigationDiagnostics`, `NavigableDestination` e `Navigator.open`/`holdLinks` já existem lá. O
  `OfflineNetworkMonitor` não existe no CoreKit iOS (o esqueleto iOS tem o seu `OfflineMonitor`).
- `ReportVisibleRoute`: cada ponto de chamada tem a sua marca (duas pilhas no mesmo dono relatam cada uma). Quando um
  fluxo por cima das abas sai, as abas não relatam de novo sozinhas: a posição delas não mudou.

## 0.1.17 - 2026-11-21

- `core`: `AnalyticsSink.setUserProperties(properties)` (propriedades duráveis com o tipo guardado em `AnalyticsValue`:
  `Text`, `Integer`, `Decimal`, `Flag`; no Mixpanel um booleano continua booleano, e o destino que só aceita texto
  recebe o `text`, `Flag(true)` → `"true"`, em ordem de nome) e `setUserProfile(properties)` (o perfil da pessoa no
  destino que tem um, o `people.set` do Mixpanel; o que vai nele é decisão do app). Os dois têm implementação padrão,
  então nenhum destino existente quebra. O `CompositeAnalyticsSink` repassa e o `UserSwitchSink` segue a chave: o que foi
  dado com ela desligada não é reentregue quando ela volta (só o id é), como no hub do iOS.
- `mixpanel`: `registerSuperProperties` e `people.set` com o tipo de cada valor. O `log`, o evento de tela e o
  `identify`/`reset` não mudam.
- `mixpanel`: o `start` só chama `optInTracking()`/`optOutTracking()` quando a escolha salva difere do opt-out gravado
  no aparelho, como o gêmeo iOS. O SDK manda um evento `$opt_in` a cada `optInTracking()`, e antes isso acontecia em
  toda abertura (nenhum app usava o módulo ainda; decisão do dono, 21/11).
- `testing`: `RecordingAnalyticsSink` (novo), o destino que grava tudo o que recebe, com `typedUserProperties` e
  `profiles`. Gêmeo do `RecordingAnalyticsClient` do iOS.
- Gêmeo do CoreKit iOS 0.1.21. Vem da migração do Homer Android para o `AnalyticsSink`.

## 0.1.16 - 2026-11-19

- `PagedResource`: o `Page` e o `PagedList` ganham `total` (opcional; `Page(items, hasMore)` continua valendo) e chega
  o `removeItems(ids, from)`: linhas que uma gravação confirmada tirou da lista saem, o total acompanha e a lista se
  completa (a próxima página, se o servidor tem mais; a primeira de novo sob o esqueleto, se esvaziou e o servidor
  ainda tem). Para endpoints offset/limit. Vem do `MyPostsRepository` do Homer (QA 26/09).
- Muda o `refresh(key)`: quem juntou uma recarga trocada no caminho recebe o resultado da que decidiu a lista (decisão
  do dono, 19/11). No Android, o recomeço velho agora é cancelado só depois que o novo está guardado: quem esperava o
  velho acordava na hora, antes do novo, e devolvia `null`.
- Gêmeo do CoreKit iOS 0.1.20.

## 0.1.15 - 2026-11-18

- `KeyedResource.reload(key)` e `PagedResource.reload(key)` (e o `reload()` de chave única): o valor (ou as linhas) da
  chave sai, a busca a caminho é largada e a chave é lida de novo sob o esqueleto. É o par barulhento do `invalidate`,
  que relê com o valor na tela. Para app cujas telas sempre leem do zero ao abrir (o Homer, decisão do dono, 18/11).
  Só acrescenta. Gêmeo do CoreKit iOS 0.1.19.

## 0.1.14 - 2026-11-18

- `mixpanel`: `MixpanelMonitoring.start(..., screenEvent:)` e `MixpanelAnalyticsSink(mixpanel, screenEvent)` recebem o
  formato do evento de tela (`MixpanelScreenEvent`: o nome do evento e a chave do nome da tela). O padrão continua
  `screen_view` com `screen_name`; um app com relatórios num formato antigo passa o dele. Gêmeo do CoreKit iOS 0.1.15.

## 0.1.13 - 2026-11-17

- Correção do motor de sync: um `sync()` (puxar para atualizar) que entrava numa rodada que só enviava (`pushPending`,
  logo depois de uma gravação local) voltava sem ler. Agora a rodada lê antes de terminar. Mesma correção no CoreKit iOS 0.1.14.

## 0.1.12 - 2026-11-17

- `sync` (novo módulo, WorkManager 2.11): o sync de um assunto offline-first, gêmeo do `CoreKitSync` do iOS 0.1.13.
  `SyncSubject`, `PullBatch`, `PushOutcome`, `SyncState`, `ConflictPolicy`, `Outbox`/`PendingChange` (o `payload` é o
  texto que o app codifica; no iOS, `Data`), `SyncEngine` (as mesmas regras e os mesmos testes) e `SyncWork`
  (`enqueueNow`, `enqueuePeriodic`, `cancel`, e `SyncEngine.runAsWork()` para o Worker do app). O envio só foi provado
  contra dublês: o primeiro app com servidor é o primeiro uso real.

## 0.1.11 - 2026-11-17

- `core`: blocos de cache para o assunto "online" (o dado é do servidor e só faz sentido com ele), vindos do Homer e
  generalizados: `KeyedResource` (um valor por chave), `PagedResource` (listas paginadas), `Loadable`/`LoadStatus`,
  `Slice`, `SessionCache`/`SnapshotCache` com `values`, e `SessionCaches` (o logout esvazia todos). A falha agora é do
  app: cada bloco recebe `mapError: (Exception) -> F?`, e `null` diz que foi um cancelamento da camada de rede do app,
  que nunca vira falha. Gêmeos dos blocos do CoreKit iOS 0.1.12.

## 0.1.10 - 2026-11-17

- `core`: `AnalyticsSink.setUserId` (quem usa o app, num app com conta; `null` no logout), `setCrashKey` e
  `addBreadcrumb` (o que vai no próximo relatório de falha), com padrão vazio. O `CompositeAnalyticsSink` repassa, e o
  `UserSwitchSink` guarda o último id e o entrega quando a chave volta a ligar. Gêmeos do CoreKit iOS 0.1.11.
- `firebase`: user ID no Analytics e no Crashlytics, chaves e trilha no Crashlytics.
- `mixpanel` (novo módulo, Mixpanel Android 8.12): `MixpanelMonitoring.start(context, token, collect, userEnabled)`
  devolve o destino atrás da chave do usuário (opt-out do SDK desligada, opt-in religada, nada sai com ela desligada
  na abertura); `identify`/`reset` pelo `setUserId`. Gêmeo do `CoreKitMixpanel` do iOS.

## 0.1.9 - 2026-11-17

Gêmeos do CoreKit iOS 0.1.10, com o comportamento de antes como padrão:

- `core`: `CollectionPolicy.shouldCollect(…, debugBuildsCollect)`, para um app cujos testadores usam build de debug.
- `billing`: `ProStore.purchase(activity, product, obfuscatedAccountId)` liga a compra à conta do app (gêmeo do
  `appAccountToken`); `BillingGateway.purchase` ganhou o parâmetro e o `FakeBillingGateway` registra
  `purchaseAccountIds`. `ProStore(productOrder = ProductOrder.AS_PLANNED)` mantém a ordem dos planos do app.

Ficam só no iOS, por não existirem aqui: vários observadores do `NavigationDiagnostics`, chaves padrão do `ReviewGate`
(aqui ele não guarda nada), CloudKit, e o período de carência (a Play devolve a assinatura em carência como comprada, e o
`EntitlementKind` daqui não carrega validade).

## 0.1.8 - 2026-11-17

- `network` (novo módulo, OkHttp 5): a parte genérica da rede do Homer Android, gêmea do `CoreKitNetwork` do CoreKit iOS
  0.1.9. O que era fixo no Homer virou escolha do app, com o comportamento dele como exemplo: o cabeçalho e o prefixo do
  token e a regra de quais rotas o levam (`AuthPolicy`), a política de retry (`RetryPolicy`, padrão igual ao do iOS),
  os segmentos de URL mascarados (`UrlRedaction`), os cabeçalhos apagados do log e a tradução de erro do `ApiCaller`.
  O cabeçalho de "não repetir" passou a se chamar `X-CoreKit-No-Retry`. Fica no app o que é de um servidor só:
  envelopes de resposta, a renovação do token, uploads.
- Regra nova no `CLAUDE.md`: API pública e pontos de extensão se avaliam pelo que um app qualquer precisaria, não pelo
  que os apps de hoje usam.

## 0.1.7 - 2026-11-17

- `core`: a chave do usuário ("Enviar estatísticas" nos Ajustes). `AnalyticsSink.setCollectionEnabled` (padrão: nada;
  o `CompositeAnalyticsSink` repassa) e `UserSwitchSink`, que envolve um destino: repassa enquanto a chave está ligada,
  nada enquanto está desligada, e avisa o SDK a cada virada. Um erro vai só com a classe e a pilha, sem a mensagem
  (`Throwable.withoutMessage()`), que pode citar o que o usuário digitou. Gêmeo do `Analytics.setCollectionEnabled`
  do CoreKit iOS 0.1.8.
- `firebase`: `FirebaseMonitoring.start(context, collect, userEnabled = true)` devolve o `FirebaseAnalyticsSink`
  dentro de um `UserSwitchSink` ligado à coleta do Firebase Analytics e do Crashlytics. Com a chave desligada na
  abertura, nada sai do aparelho. Acréscimo: a chamada de antes continua igual.

## 0.1.6 - 2026-11-16

- `compose`: `LaunchedOnce` guarda a marca de "já carregou" no `ViewModelStoreOwner` (o da entrada, com o
  `rememberViewModelStoreNavEntryDecorator`, ou o da Activity), e não mais no estado salvo. Depois da morte do processo
  ou com "Não manter atividades", o estado salvo voltava dizendo que a carga terminou, ao lado de uma ViewModel nova e
  vazia: a carga não rodava e a tela ficava presa no esqueleto. Agora a marca some junto com a ViewModel, e o estado
  salvo guarda só um id do ponto de chamada (duas cargas no mesmo dono não dividem a marca). A chamada continua
  `LaunchedOnce(key) { }`; o novo parâmetro opcional `owner` aceita outro dono. O contorno
  `key(viewModel) { LaunchedOnce(viewModel) { … } }` deixa de ser necessário. O gêmeo iOS (`onFirstAppear` assíncrono)
  não muda: o `@State` dele não sobrevive à morte do processo, então a marca já some junto com a tela.
- `testing`: `ArchitectureCheck` e `ArchitectureRule`, o porte do CoreKit iOS com o mesmo contrato: uma regra é um nome,
  um filtro pelo caminho relativo à raiz e uma expressão regular proibida; linhas de comentário são puladas (aqui também
  as do KDoc, que começam com `*`); pastas proibidas entram no relatório; a saída é "caminho:linha: regra: código",
  ordenada e sem repetição. Lê os `.kt` sob a raiz. `entityTypeNames` lê as classes `@Entity` do Room, gêmeo do
  `modelTypeNames` (`@Model`) do iOS, para a regra "tela não segura objeto do banco".

## 0.1.5 - 2026-11-16

- `compose`: `LaunchedOnce`, para a carga inicial da tela. O `LaunchedEffect(viewModel) { viewModel.load() }` carregava
  de novo a cada volta à tela e a cada recriação da Activity; aqui roda uma vez por entrada na pilha. Sair antes de
  terminar cancela a carga, e a próxima aparição roda de novo. Gêmeo do `onFirstAppear` assíncrono do CoreKit iOS.

## 0.1.4 - 2026-11-13

- `billing`: o padrão de `ProProduct.chargedAtPurchaseMicros` segue o `freeTrial`. Um produto montado à mão com teste
  grátis (o fixture de um teste, um fake) informava o preço cheio como cobrado; o da Play já vinha certo.

## 0.1.3 - 2026-11-13

Rodada de paridade com o CoreKit iOS: o que o iOS resolveu e também acontecia no Android.

- `core`: `CollectionPolicy.shouldCollect(debugOptIn = …)`. Um build de debug coleta quando quem desenvolve pede, para
  conferir os eventos (o `--analytics-debug` do iOS); a rodada automatizada nunca coleta, nem com ele.
- `firebase`: `FirebaseMonitoring.isDebugViewEnabled(context)`, o interruptor desse pedido: a mesma propriedade do
  DebugView do Firebase (`adb shell setprop debug.firebase.analytics.app <pacote>`), então os eventos vão só para o
  DebugView e ficam fora dos relatórios.
- `firebase`: o `screen_view` leva `screen_class` com o nome da tela. Sem ele o GA4 punha a Activity, e num app de uma
  Activity só toda tela caía numa linha do relatório de telas.
- `core`/`firebase`: `PurchaseRevenue.itemName` (padrão: o `itemId`), e o item do `purchase` leva preço, moeda e
  quantidade, como no iOS; sem eles os relatórios por produto ficavam sem receita.
- `billing`: `ProProduct.chargedAtPurchaseMicros`/`chargedAtPurchaseCents`, o que a compra cobra na hora (zero quando
  começa com teste grátis). É o valor da receita da venda; o preço de lista inflava a receita dos trials.
- `billing`: `ProStore.force(kind)`, o `force(_:)` do iOS: qualquer direito até o fim do processo, sem perguntar à Play
  e sem guardar nada (o grátis numa conta com vitalício, por exemplo). `forcePro()` continua, como atalho.
- `billing`: a compra que a Play acabou de confirmar dá o Pro mesmo que a consulta seguinte falhe ou ainda não a traga;
  sem resposta, ela só sobe o direito, nunca o rebaixa. Antes, quem acabava de pagar ficava no grátis até a próxima
  volta ao app.
- `billing`: o direito guardado só vale enquanto o estado é `UNKNOWN`. Uma resposta da Play que chegava durante a
  leitura da memória era sobrescrita por ela, e uma assinatura vencida voltava a ser Pro.

Avaliado e não portado: a validade da assinatura guardada (a Play não dá a data de vencimento ao app), o reembolso que
chega pelas atualizações (no Android ele só some da consulta, que já é a verdade) e as consultas em fila (a trava das
consultas já as serializa, na ordem de chegada). Na navegação e na avaliação as regras comuns já eram iguais; o resto
do iOS é problema só de lá.

## 0.1.2 - 2026-11-10

- `database` (módulo novo): `KeepCorruptDatabaseFactory`. O Android apaga sozinho o arquivo de um banco que o SQLite
  acusa de corrompido e abre outro vazio; com a fábrica no `openHelperFactory` do Room o arquivo fica e a abertura
  lança, para o app mostrar a tela de recuperação.

## 0.1.1 - 2026-11-09

- `billing`: a busca de produtos devolve `ProductsAnswer`: uma falha parcial mantém os planos que carregaram, e
  "não deu para falar com a Play" (`unavailable`) é distinto de "a busca falhou" (`error`). Quebra só para quem
  implementa `BillingGateway`; o `FakeBillingGateway` continua com `products`.
- `billing`: a conexão com a Play tem teto de 10 s; sem ele, um serviço que nunca responde prendia "Restaurar compras"
  e o catálogo para sempre.

## 0.1.0 - 2026-11-09

- `core`: `SingleFlight`, `KeyedSingleFlight`, `Entitlement`/`EntitlementState`, `AppDispatchers`, `stateInScreen`,
  `GeneratedFiles.purge`, `SystemZoneClock`.
- `compose`: `Navigator`/`NavigationState` com a trava de chave repetida no topo, `SavedDraft`, `TrackOnce`,
  `ObserveEvents`.
- `testing`: `MainDispatcherRule`, `FakeEntitlement`.
- `core`: `AnalyticsSink` (com o destino nulo e o composto), `CollectionPolicy`, `ReviewGate`.
- `billing`: `ProStore` sobre o `BillingGateway` (direito guardado, estado `UNKNOWN` com teto de espera, consulta que
  falha não muda nada, compra sempre reconhecida), `PlayBillingGateway`, `FakeBillingGateway`.
- `firebase`: `FirebaseMonitoring.start` e `FirebaseAnalyticsSink`.
- `review`: `StoreReview.request`.
- `ktlint.gradle` para os apps aplicarem direto do submódulo, com entradas e saídas declaradas (não roda sem mudança).
- `compose`: `TrackAppearance` (a conta do `.onAppear`: conta na volta, nunca na recriação) e `processScoped` (estado
  salvo que não atravessa a morte do processo). Vieram da adoção no Homer.
- `core`: `SingleFlight.launchJob`, para quem precisa do `Job`; `GeneratedFiles.purge(olderThan)`.
- `compose`: `SavedStateHandle.optionalDraft` e `draft(restoreIf)`, para não retomar formulário intocado.
- `core`: `Entitlement.isProFlow`.
- `billing`: em `ALREADY_OWNED` o observador fecha a tentativa antes da nova consulta à Play.
