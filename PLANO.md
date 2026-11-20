# MMRota — Diagnóstico e Plano Técnico

> Documento de trabalho: por que o app "não lê a tela", o que foi corrigido nesta rodada
> e o que vem depois. Data: novembro/2026.

---

## 1. Resumo executivo

O problema **não é Kotlin e não é o Jetpack Compose**. Trocar para React Native (ou
qualquer framework JS/Flutter) **pioraria** o projeto: nenhum deles consegue implementar
`AccessibilityService` — a única API Android capaz de ler texto de outro app. Em React
Native ou Flutter você seria obrigado a escrever o mesmo leitor em Kotlin nativo e expor
via ponte (Native Module / Platform Channel). Ou seja: o esforço de troca seria 100% custo,
0% ganho na leitura.

Evidência de que o caminho nativo é o correto:

| Produto | Como lê a oferta |
|---|---|
| GigU / StopClub (2M+ motoristas) | `AccessibilityService` (declarado no próprio Play Store) |
| Maxymo / DSW / Rebu / Rota App | `AccessibilityService` (+ overlay) |
| `cnexans/panauber` (open source) | `AccessibilityService` + `takeScreenshot()` + ML Kit OCR |
| `dadski72/IDeliver` (open source) | `NotificationListenerService` (primário) + `AccessibilityService` (secundário) |

O que precisa mudar é a **arquitetura de captura e o parser** — e não a linguagem.

---

## 2. Causas raiz encontradas no código atual

Listadas por impacto real em "não lê a tela":

### C1 — Uso exclusivo de `rootInActiveWindow` (crítico)
`OfferAccessibilityService` só lê a janela ativa e ainda **descarta o evento** quando
`rootInActiveWindow.packageName != event.packageName`:

```kotlin
val activePkg = rootInActiveWindow?.packageName?.toString() ?: "null"
if (activePkg != pkg) { log("...pulando"); return }
```

Isso quebra exatamente o caso mais comum na rua: o motorista está no **Waze/Maps** e o
cartão de oferta do Uber/99 aparece numa **janela flutuante** do app de corrida. A janela
ativa continua sendo o Waze → todo evento é descartado. É por isso que o StopClub anuncia
como diferencial "faz leitura do cartão da Uber e 99 mesmo quando você está no Waze".
O projeto já declara `flagRetrieveInteractiveWindows` no XML, mas **nunca usa `windows`**.

### C2 — `flagRequestTouchExplorationMode` no serviço (crítico)
O XML de configuração pede *touch exploration* — modo de leitor de tela (TalkBack). Isso
não é necessário para ler a árvore, altera o comportamento de toque do aparelho, e em
várias ROMs (MIUI, One UI, ColorOS) faz o serviço ser tratado como leitor de tela, com
árvore incompleta ou o serviço nem sendo ativado corretamente.

### C3 — Falta `flagIncludeNotImportantViews` (alto)
Sem essa flag, todo nó marcado como "não importante para acessibilidade" é omitido. Em
telas desenhadas com hierarquia dinâmica (caso dos cartões de oferta), é comum o texto do
valor/km ficar dentro de um container assim — o serviço "vê" a tela e coleta quase nada.

### C4 — Gate do parser exigia palavra-chave de corrida (alto)
`OfferParser.parse()` retornava `null` se o texto não contivesse "corrida", "viagem",
"oferta" etc. O cartão de tarifa antecipada do Uber frequentemente mostra só
`R$ 25,20 · 4,91 · 5 min (1,4 km) · 26 min (9,8 km) · Aceitar`. Já sabemos que a origem é
o app do motorista (o serviço filtrou pelo pacote), então exigir a palavra-chave gerava
**falso negativo silencioso** — a tela era lida e a oferta era descartada.

### C5 — Duração errada → R$/hora errado (alto, afeta a decisão)
O cartão tem dois blocos: `5 min (1,4 km)` (embarque) e `26 min (9,8 km)` (viagem). O
parser pegava o **primeiro** "min" = 5, enquanto a distância pegava o **maior** km = 9,8.
Resultado: R$/hora superestimado em ~5× e semáforo verde em corrida ruim.
(No exemplo da GigU: R$ 25,20 / 31 min · 60 = R$ 48,77/h — a duração é a da viagem.)

### C6 — Log síncrono em arquivo a cada evento (alto, indireto)
`log()` abre `FileWriter` e escreve em **toda** `AccessibilityEvent`, inclusive de apps
irrelevantes, na thread principal do serviço. Isso gera jank, ANR e — pior — o Android
pode **desativar o serviço de acessibilidade**. Serviço desativado = não lê nada.

### C7 — Whitelist de pacotes incompleta (médio)
Faltam pacotes reais de motorista: `sinet.startup.indriver.driver` (inDrive Driver),
`ee.mtakso.driver` (Bolt em vários mercados), além de Cabify/Máximo. Correspondência por
prefixo evita quebrar em variantes (`com.ubercab.driver.*`).

### C8 — Processamento da oferta dentro do ViewModel da Activity (arquitetural)
`AccessibilityService → OfferBus (replay = 0) → MainViewModel → notificação + overlay`.
Se a Activity foi destruída (pressão de memória) não há assinante: `tryEmit` **descarta a
oferta em silêncio** e não aparece nem notificação nem overlay. Também há risco de
oferta duplicada ao recriar a Activity. Correção definitiva: mover o processamento para
um serviço singleton (ver Fase 2). Não foi alterado nesta rodada para não misturar
refatoração com correção.

---

## 3. O que foi corrigido nesta rodada

- `accessibility_service_config.xml`: removido `flagRequestTouchExplorationMode`;
  adicionados `flagIncludeNotImportantViews`, `canTakeScreenshot`, `typeWindowsChanged`,
  `notificationTimeout` 200 ms → 120 ms.
- `OfferAccessibilityService`: varredura de **todas as janelas** (`windows`) agrupando
  texto por plataforma; fallback para `rootInActiveWindow`; uso de `event.source`;
  filtro de pacotes por prefixo; orçamento de nós por varredura; throttle unificado de
  200 ms; log assíncrono com rotação de arquivo; snapshot da última leitura para
  diagnóstico.
- `OfferParser`: mapa de pacotes por prefixo; gate relaxado (valor + qualquer sinal de
  corrida); pareamento `min ↔ km` para separar embarque de viagem e corrigir R$/hora.
- Card de diagnóstico do overlay: botão **Compartilhar log** (o loop de depuração sem
  precisar de PC).
- Novos testes unitários para pacotes, gate relaxado e pareamento min/km.

---

## 4. Roadmap

### Fase 2 — Robustez de captura (próxima)
1. `OfferProcessor` singleton (fora do ViewModel) + `OfferBus` com `replay = 1` e
   dedupe por id, para notificação/overlay funcionarem com o app fechado.
2. Preferir `event.source`/`AccessibilityNodeInfo.refresh()` antes de re-varrer tudo.
3. OCR de fallback: `AccessibilityService.takeScreenshot()` (API 30+) + ML Kit Text
   Recognition para telas desenhadas em `SurfaceView`/Skia, com cache de 1 leitura por
   oferta e descarte de frames idênticos.
4. Dicionário por plataforma: lista de `viewIdResourceName` conhecidos (Uber/99) como
   caminho rápido, com heurística como fallback.
5. Telemetria local de acerto: para cada oferta, guardar o texto bruto e o resultado do
   parser — permite afinar regex com dados reais em vez de adivinhação.

### Fase 3 — Produto
6. Voz ("corrida verde, R$ 2,10/km, 48/h") — mãos no volante.
7. Captura da tela da oferta para o histórico (auditoria de valor pago).
8. Exportação do dataset de ofertas/recusas para CSV e gráfico de metas por dia.

### Fase 4 — Distribuição
9. Testar em Android 9–16, com MIUI/One UI/ColorOS (onde o serviço é mais sensível).
10. Revisar política do Play Store para `AccessibilityService` (declaração de uso) e o
    risco de conflito com os termos das plataformas — o MMRota **não** clica nem
    aceita/recusa, apenas informa, o que é o posicionamento mais seguro.

---

## 5. Como validar na rua (roteiro de 5 minutos)

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
# ativar o leitor
adb shell settings put secure enabled_accessibility_services \
  com.mmrota/com.mmrota.service.OfferAccessibilityService
adb shell settings put secure accessibility_enabled 1

# acompanhar em tempo real
adb logcat -s MMRotaAccess MMRotaParser

# puxar o log persistido do aparelho
adb shell run-as com.mmrota cat files/mmrota_diagnostic.log
```

Interpretação:
- `Nenhuma janela de plataforma encontrada` → o app de corrida não expõe a janela:
  caminho para OCR (Fase 2, item 3).
- `Texto coletado (N únicos)` com N baixo (< 5) → árvore pobre: conferir
  `flagIncludeNotImportantViews` e o fabricante.
- `Texto não parece uma oferta` com texto legível → ajustar regex com base no texto
  impresso no log.
- Nada aparece → serviço não está ativo (verificar em Configurações → Acessibilidade) ou
  o pacote não está no mapa (`OfferParser.platformFor`).

---

## 6. Limitações conhecidas (honestidade técnica)

- Sem um aparelho com Uber/99 instalados, a validação possível aqui é **build + testes
  unitários do parser**. A confirmação de leitura real depende do roteiro acima.
- Se o app de corrida desenhar a oferta em `SurfaceView`/Flutter, a árvore de
  acessibilidade não tem texto — só OCR resolve (Fase 2).
- `FLAG_SECURE` em algumas telas pode bloquear `takeScreenshot()`; nesse caso não há
  solução sem root, apenas a leitura por árvore/notificação.
- O MMRota não automatiza aceite/recusa. Manter assim reduz risco de conta e de política
  da loja.
