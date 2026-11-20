# MMRota — Calculadora de ganhos para motoristas de app

Aplicativo Android nativo (Kotlin + Jetpack Compose) para avaliar ofertas de corrida antes de aceitar: **R$/km**, **R$/hora**, **nota do passageiro** e **lucro líquido** já descontando os custos do veículo. Inspirado em GigU/StopClub, DSW, Rebu, Rota App, Zeca e Maxymo — sem login, sem assinatura, 100% local.

## Funcionalidades

### Leitura de ofertas de outros apps (AccessibilityService)
- `OfferAccessibilityService` lê a tela dos apps de motorista **Uber, 99, inDrive, Bolt, Cabify e Máximo** e transforma a oferta em dados estruturados
- Varre **todas as janelas** (`windows`), não só a janela ativa: lê o cartão de oferta mesmo com o Waze/Maps em primeiro plano
- Parser tolerante a pt-BR: `R$ 1.234,56`, `12,3 km`, `8 min`, `4,9 ★`, `26 min (9,8 km)`
- Blocos `duração + distância` separam **embarque** de **viagem** — o R$/hora usa a duração da viagem, não a do embarque
- Throttle de 200 ms e dedupe por assinatura (15 s) para não duplicar a mesma oferta
- Pacotes reconhecidos por prefixo (`OfferParser.platformFor`); nada sai do aparelho
- Log assíncrono com rotação em `files/mmrota_diagnostic.log` (sem I/O no caminho quente)
- Caminho: `AccessibilityService` → `OfferBus` (SharedFlow) → `MainViewModel.onRideOfferReceived`
- Ativação: **Configurações → Leitura de ofertas → Ativar leitor** (abre as configurações de acessibilidade do Android). O app lê o estado real do sistema e mostra se o serviço está ativo
- Habilitação via adb: `adb shell settings put secure enabled_accessibility_services com.mmrota/com.mmrota.service.OfferAccessibilityService`

### Oferta de corrida
- Ganho bruto, **ganho por km**, **ganho por hora**, distância, duração, surto e nota do passageiro
- **Lucro líquido** = ganho − (km × custo por km)
- Semáforo de rentabilidade: 🟢 Excelente (≥30%) · 🔵 Bom (15–30%) · 🟡 Baixo (0–15%) · 🔴 Prejuízo
- Botões Aceitar / Recusar e tela de detalhes completos

### Filtros de recusa automática
- Ganho mínimo por km e por hora
- Nota mínima do passageiro
- Lucro líquido mínimo
- Distância máxima até o passageiro
- Surto desfavorável
- Tela "Testar filtros" simula uma oferta com os limites atuais e mostra a decisão

### Custos do veículo
- Preço do combustível e consumo (km/L)
- Manutenção e depreciação por km
- Seguro e outros custos fixos mensais
- Cálculo automático de custo por km e custo por hora

### Estatísticas
- Resumo do dia: bruto, líquido, margem, corridas, distância, tempo, médias e melhor corrida
- Histórico dos últimos 30 dias com gráfico de ganhos por dia
- Taxa de aceitação e recusas automáticas

### Alertas
- Notificação da oferta com todos os indicadores
- **Overlay flutuante** arrastável sobre outros apps (requer permissão "Sobrepor a outros apps")
- Tema claro/escuro

### Exportação
- **CSV** (planilhas) e **JSON** (backup com configurações + corridas)
- Compartilhamento via folha de compartilhamento do Android (FileProvider)

## Como compilar

```bash
cd MMRota
./gradlew assembleDebug
# APK em app/build/outputs/apk/debug/app-debug.apk
```

Instalar no aparelho conectado (depuração USB ativa):

```bash
./gradlew installDebug
# ou
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requisitos: JDK 17+ (testado com JDK 21), Android SDK 34, Android 8.0+ (API 26).

## Testes

```bash
./gradlew :app:testDebugUnitTest
```

34 testes cobrem custo por km, lucro líquido, R$/km, R$/h, as regras de recusa automática
e o parser de ofertas (`OfferParserTest`: valores pt-BR, km, minutos, nota, pacotes por prefixo,
cartão real com embarque + viagem e gate sem palavra-chave).

Diagnóstico do leitor (o que foi corrigido e o que vem depois): veja **[PLANO.md](PLANO.md)**.
O card **⚙ Diagnóstico** do overlay tem o botão **Compartilhar log de leitura**.

## Estrutura

```
app/src/main/java/com/mmrota/
├── data/
│   ├── model/        RideOffer, UserSettings, DailySummary/MonthlySummary
│   ├── db/           Room (AppDatabase, DAOs, Converters)
│   └── repository/   RideRepository
├── di/               Hilt (DatabaseModule, ServiceModule)
├── service/          RideCalculationService, NotificationService, RideOverlayService
│                     OfferAccessibilityService, OfferParser, OfferBus
├── ui/
│   ├── components/   Componentes reutilizáveis (cards, campos, toggles)
│   ├── screen/       Home, Detalhe, Configurações, Estatísticas, Custos, Filtros, Exportar
│   ├── navigation/   AppNavHost
│   ├── theme/        Material 3
│   └── viewmodel/    MainViewModel
├── MMRotaApplication.kt
└── ui/main/MainActivity.kt
```

Stack: Kotlin 1.9.22 · Jetpack Compose (Material 3) · Room 2.6.1 · Hilt 2.48 · Coroutines/Flow · Navigation Compose · kotlinx.serialization · Gradle 8.6 / AGP 8.4.

## Observações

- O botão **+** continua simulando ofertas, útil para teste dos filtros sem precisar abrir o app de corrida.
- A leitura real depende do `AccessibilityService` estar habilitado nas configurações do Android; sem isso, só a simulação funciona.
- O parser é heurístico (texto da tela), então layouts muito diferentes dos apps podem exigir ajuste nas regex de `OfferParser`.
- Recusa automática/pausa de outros apps (estilo Maxymo) não está incluída — o MMRota calcula e sinaliza, mas quem aceita/recusa é o motorista.
- Todos os dados ficam no aparelho (Room). Não há conta, login ou envio de dados. O banco está em `version = 2`; `fallbackToDestructiveMigration()` recria as tabelas quando o schema muda (dados locais são perdidos na atualização).

Projeto independente, não afiliado às empresas citadas.
