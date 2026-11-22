package com.mmrota.service

import com.mmrota.data.model.Platform
import com.mmrota.data.model.RideOffer
import java.util.UUID
import java.util.regex.Pattern

/**
 * Parser das ofertas exibidas pelos apps de motorista.
 *
 * Estratégia em camadas — funciona tanto para telas completas quanto para
 * notificações truncadas do Android:
 *
 * 1. Regex amplas para extrair valores, km, minutos, nota e surto
 * 2. Heurística de estrutura: valor + sinal de corrida = oferta provável
 * 3. Blocos "duração + distância" separam embarque de viagem
 * 4. Fallback por OCR (texto vindo da tela inteira)
 *
 * Formatos suportados (pt-BR e en-US):
 * - Moeda: R$ 1.234,56 | R$ 123,45 | R$ 12,3 | R$ 123 | R$123,45 | R$ 25.20
 * - Distância: 12,3 km | 5 km | 1,2km | 12.3 km | 12 km
 * - Duração: 8 min | 1h 30min | 1h30m | 1 h 05 min
 * - Nota: 4,9 ★ | 4.91 ★ | ★ 4,9 | nota 4.5 | 4,9 estrelas
 * - Surto: 1,3x | 2x | surge 1.5
 */
object OfferParser {

    // ──────────────────────────────────────────────────────────────
    // Regex compiladas (otimização)
    // ──────────────────────────────────────────────────────────────

    /**
     * Número monetário: "1.234,56" | "1.234" | "25,20" | "25.20" | "25"
     * A ordem das alternativas importa para não cortar "25.20" em "25".
     */
    private const val MONEY = """(\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+[.,]\d{1,2}|\d+)"""

    /** Moeda com R$ (com ou sem espaço). */
    private val CURRENCY_PATTERNS = listOf(
        Pattern.compile("""R\$\s*$MONEY"""),
        Pattern.compile("""R\$\s*(\d{1,3}(?:\.\d{3})*(?:,\d{1,2})?)"""),
    )

    /** Moeda alternativa sem "R" — usada em notificações truncadas. */
    private val DOLLAR_SIGN_PATTERNS = listOf(
        Pattern.compile("""\$\s*$MONEY"""),
    )

    /** Qualquer número seguido de "km" — decimais e inteiros. */
    private const val KM_PATTERN_STR = """(\d+(?:[.,]\d+)?)\s*km"""
    private val KM_PATTERN = Pattern.compile(KM_PATTERN_STR, Pattern.CASE_INSENSITIVE)

    /** Distância até o passageiro (pickup): "2,3 km até você" | "a 3 km" | "pickup 2km" */
    private val PICKUP_KM_PATTERNS = listOf(
        Pattern.compile("""(?:até|pickup|busca|distância\s*do\s*passageiro|distance\s*to\s*pickup)\s*[:\-]?\s*(\d+(?:[.,]\d+)?)\s*km""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""a\s*(\d+(?:[.,]\d+)?)\s*km\s*(?:de|da|do|dist)""", Pattern.CASE_INSENSITIVE),
    )

    /**
     * Bloco "duração + distância" como aparece no cartão de oferta:
     * "26 min (9,8 km)" (Uber/99) — usado para separar embarque de viagem.
     */
    private val TRIP_BLOCK_MIN_KM = Pattern.compile(
        """(\d{1,3})\s*(?:min|minutos?)\s*[\(\-–—]?\s*(\d+(?:[.,]\d+)?)\s*km""",
        Pattern.CASE_INSENSITIVE
    )

    /** Mesmo bloco na ordem inversa: "9,8 km · 26 min" (notificações e resumos). */
    private val TRIP_BLOCK_KM_MIN = Pattern.compile(
        """(\d+(?:[.,]\d+)?)\s*km\s*[·\-–—|]?\s*(\d{1,3})\s*(?:min|minutos?)""",
        Pattern.CASE_INSENSITIVE
    )

    /** Minutos: 8 min | 12 min | 1h 30min | 1h30m | 90 min */
    private val MINUTES_PATTERNS = listOf(
        Pattern.compile("""(\d{1,2})\s*h\s*(\d{1,2})\s*(?:min|m)\b""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""(\d{1,2})\s*h(\d{1,2})m\b""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""(\d{1,3})\s*min""", Pattern.CASE_INSENSITIVE),
    )

    /** Nota: 4,9 ★ | 4.91 ★ | ★ 4,9 | nota 4.5 | rating 4.5 | 4,9 estrelas */
    private val RATING_PATTERNS = listOf(
        Pattern.compile("""(\d[.,]\d{1,2})\s*(?:★|⭐)"""),
        Pattern.compile("""(?:★|⭐)\s*(\d[.,]\d{1,2})"""),
        Pattern.compile("""nota\s*[:\-]?\s*(\d[.,]\d{1,2})""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""rating\s*[:\-]?\s*(\d[.,]\d{1,2})""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""(\d[.,]\d{1,2})\s*estrelas?""", Pattern.CASE_INSENSITIVE),
    )

    /** Surto: 1,3x | 2x | surge 1.5 */
    private val SURGE_PATTERNS = listOf(
        Pattern.compile("""surge\s*[:\-]?\s*(\d(?:[.,]\d)?)\s*[x×]?""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""(\d(?:[.,]\d)?)\s*[x×]""", Pattern.CASE_INSENSITIVE),
    )

    /** Palavras-chave de ação (aceitar/recusar) */
    private val ACCEPT_KEYWORDS = setOf("aceitar", "aceito", "aceite", "confirmar", "confirm", "sim", "yes", "ok")
    private val REJECT_KEYWORDS = setOf("recusar", "recuso", "rejeitar", "rejeito", "não", "nao", "no", "cancelar", "cancel", "decline")

    /**
     * Textos que só aparecem DEPOIS do aceite, na condução da viagem.
     * A tela de viagem em andamento também mostra R$ + km + min, então sem esse
     * veto ela era lida como uma nova oferta a cada 12s (falso positivo).
     */
    private val ACTIVE_TRIP_KEYWORDS = setOf(
        "finalizarviagem", "finalizaraviagem", "concluirviagem", "encerrarviagem",
        "iniciarviagem", "iniciaraviagem", "cheguei", "aguardandopassageiro",
        "aguardandoopassageiro", "emviagem", "viagememandamento", "emandamento",
        "acaminhododestino", "navegar", "deslizepara", "corridaemandamento"
    )

    /**
     * Rótulos que indicam que um cartão de oferta está na tela. O cartão do
     * Uber/99 sempre tem um botão de aceitar; a tela de viagem em andamento não.
     */
    private val OFFER_BUTTON_KEYWORDS = setOf(
        "aceitar", "aceite", "aceito", "accept", "novaoferta", "novasolicitacao",
        "novasolicitacaodeviagem", "novaviagem", "novacorrida", "novopedido"
    )

    /** Palavras-chave de corrida/viagem/solicitação. */
    private val RIDE_KEYWORDS = setOf(
        "corrida", "viagem", "solicita", "oferta", "nova solic",
        "pedido", "trip", "ride", "request", "match", "passageiro",
    )

    /** Textos promocionais que contêm "viagem"/"corrida" mas não são ofertas. */
    private val PROMO_KEYWORDS = setOf(
        "crédito", "credito", "cupom", "desconto", "promoção", "promocao",
        "promo", "cashback", "saldo", "carteira", "indique", "indicação", "indicacao",
        "oportunidade", "oportunidades", "ganho", "ganhos", "bônus", "bonus",
        "tendência", "tendências", "meta", "desafio", "prêmio",
    )

    // Bloqueia valores precedidos por "+" — indicam bônus promocional, não ganho de corrida.
    private val BONUS_PREFIX_PATTERN = Pattern.compile("""[+\+]?\s*R\$\s*\d""")

    // ──────────────────────────────────────────────────────────────
    // API pública
    // ──────────────────────────────────────────────────────────────

    /**
     * Verifica se o texto parece conter dados de uma oferta de corrida.
     * Aceita também notificações truncadas (sem botão aceitar/recusar).
     */
    /** Retorna true apenas se o texto tem +R$ MAS nenhum valor monetário legítimo sem "+" — isso exclui ofertas reais com surcharge como "R$ 12,01 ... +R$ 1,84". */
    private fun isBonusPrefix(text: String): Boolean {
        val bonusCount = BONUS_PREFIX_PATTERN.matcher(text).results().count()
        // Remove todas as ocorrências de +R$ e verifica se sobra algum R$ válido
        val afterRemovingBonus = BONUS_PREFIX_PATTERN.matcher(text).replaceAll("")
        val hasRealValue = CURRENCY_PATTERNS.any { p -> p.matcher(afterRemovingBonus).find() }
        return bonusCount > 0 && !hasRealValue
    }

    fun isLikelyOffer(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()

        val hasCurrency = CURRENCY_PATTERNS.any { it.matcher(text).find() }
        val hasDollarSign = DOLLAR_SIGN_PATTERNS.any { it.matcher(text).find() }
        val hasMoney = hasCurrency || hasDollarSign
        val hasAction = ACCEPT_KEYWORDS.any { lower.contains(it) } ||
            REJECT_KEYWORDS.any { lower.contains(it) }
        val hasRideKeyword = RIDE_KEYWORDS.any { lower.contains(it) }
        val hasDistance = KM_PATTERN.matcher(text).find()
        val hasRating = RATING_PATTERNS.any { p -> p.matcher(text).find() }
        val hasMinutes = MINUTES_PATTERNS.any { p -> p.matcher(text).find() }

        // Promoção/desconto com valor não é oferta, mesmo citando "viagem".
        val isPromo = PROMO_KEYWORDS.any { lower.contains(it) } &&
            !hasAction && !hasDistance && !hasMinutes && !hasRating
        if (isPromo) return false

        // Bônus promocional isolado (ex.: "+R$ 10,25" sem km/min) não é oferta.
        // Quando +R$ aparece junto com dados reais de viagem (R$ X +R$ Y N min Z km),
        // o contexto estrutural valida como oferta legítima.
        val hasStructuralSignal = hasDistance || hasMinutes || hasRating || hasRideKeyword
        if (isBonusPrefix(text) && !hasStructuralSignal) return false

        if (hasMoney && hasAction) return true
        if (hasMoney && hasRideKeyword) return true
        if (hasMoney && (hasDistance || hasRating || hasMinutes)) return true
        return false
    }

    /** Texto normalizado sem acento/pontuação, para casar marcadores do OCR. */
    fun compact(text: String): String {
        val noAccents = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return noAccents.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    /**
     * Verdadeiro quando o texto é de uma viagem já aceita ("finalizar viagem",
     * "cheguei ao destino"...). Se houver um cartão de oferta junto (botão
     * aceitar / "nova viagem"), o cartão manda — o motorista pode receber uma
     * viagem encadeada enquanto termina a atual.
     */
    fun isActiveTripScreen(text: String): Boolean {
        val c = compact(text)
        if (c.isEmpty()) return false
        val activeTrip = ACTIVE_TRIP_KEYWORDS.any { c.contains(it) }
        if (!activeTrip) return false
        return OFFER_BUTTON_KEYWORDS.none { c.contains(it) }
    }

    /** O cartão de oferta (botão aceitar, "nova solicitação") está no texto? */
    fun hasOfferButton(text: String): Boolean {
        val c = compact(text)
        return c.isNotEmpty() && OFFER_BUTTON_KEYWORDS.any { c.contains(it) }
    }

    /** Duração + distância de um trecho do cartão de oferta. */
    data class TripBlock(val minutes: Int, val km: Double)

    /**
     * Extrai os blocos "duração + distância" na ordem em que aparecem.
     * No cartão do Uber/99 o primeiro bloco é o embarque e o segundo é a viagem.
     */
    fun extractTripBlocks(text: String): List<TripBlock> {
        val found = LinkedHashSet<TripBlock>()

        var m = TRIP_BLOCK_MIN_KM.matcher(text)
        while (m.find()) {
            val minutes = m.group(1)?.toIntOrNull() ?: continue
            val km = toDoubleOrNull(m.group(2) ?: "") ?: continue
            if (minutes in 1..600 && km > 0.0 && km < MAX_KM) found.add(TripBlock(minutes, km))
        }

        m = TRIP_BLOCK_KM_MIN.matcher(text)
        while (m.find()) {
            val km = toDoubleOrNull(m.group(1) ?: "") ?: continue
            val minutes = m.group(2)?.toIntOrNull() ?: continue
            if (minutes in 1..600 && km > 0.0 && km < MAX_KM) found.add(TripBlock(minutes, km))
        }

        return found.toList()
    }

    /**
     * Sinais encontrados no texto. Usado para exigir mais de uma evidência
     * antes de aceitar uma leitura como oferta (reduz falso positivo).
     */
    data class OfferSignals(
        val hasValue: Boolean,
        val hasDistance: Boolean,
        val hasDuration: Boolean,
        val hasRating: Boolean,
        val hasAction: Boolean,
        val hasRideKeyword: Boolean,
        val hasBrand: Boolean,
        val isPromo: Boolean,
        val isBonus: Boolean,
        /** Botão de aceitar / "nova solicitação" presente no texto. */
        val hasOfferButtonLike: Boolean
    ) {
        val score: Int
            get() = listOf(
                hasAction, hasDistance, hasDuration, hasRating, hasRideKeyword, hasBrand
            ).count { it }
    }

    fun signals(text: String): OfferSignals {
        if (text.isBlank()) {
            return OfferSignals(false, false, false, false, false, false, false, false, false, false)
        }
        val lower = text.lowercase()
        val hasValue = CURRENCY_PATTERNS.any { it.matcher(text).find() } ||
            DOLLAR_SIGN_PATTERNS.any { it.matcher(text).find() }
        val hasAction = ACCEPT_KEYWORDS.any { lower.contains(it) } ||
            REJECT_KEYWORDS.any { lower.contains(it) }
        return OfferSignals(
            hasValue = hasValue,
            hasDistance = KM_PATTERN.matcher(text).find(),
            hasDuration = MINUTES_PATTERNS.any { it.matcher(text).find() },
            hasRating = RATING_PATTERNS.any { it.matcher(text).find() },
            hasAction = hasAction,
            hasRideKeyword = RIDE_KEYWORDS.any { lower.contains(it) },
            hasBrand = platformFromText(text) != null,
            isPromo = PROMO_KEYWORDS.any { lower.contains(it) } && !hasAction,
            isBonus = isBonusPrefix(text),
            hasOfferButtonLike = hasOfferButton(text)
        )
    }

    /**
     * Exige valor + contexto real de oferta. Em telas/OCR usamos
     * [requireActionButtons] = true porque o cartão sempre mostra Aceitar/Recusar;
     * em notificações não há botões, então a marca + distância serve como contexto.
     */
    fun isStrongOffer(text: String, requireActionButtons: Boolean = false): Boolean {
        val s = signals(text)
        if (!s.hasValue || s.isPromo || s.isBonus) return false
        // Tela de viagem em andamento não é oferta.
        if (isActiveTripScreen(text)) return false
        if (requireActionButtons) {
            val context = s.hasAction ||
                (s.hasRideKeyword && s.hasDistance && s.hasDuration) ||
                (s.hasDistance && s.hasDuration && s.hasRating)
            return context && s.score >= 2
        }
        val context = s.hasAction ||
            (s.hasDistance && s.hasDuration) ||
            (s.hasDistance && s.hasRating) ||
            (s.hasBrand && s.hasDistance)
        return context && s.score >= 2
    }

    /** Extrai o primeiro valor monetário válido encontrado no texto. */
    fun extractEarnings(text: String): Double? = extractBestEarnings(text)

    /** Extrai todas as distâncias em km encontradas no texto (ordem de aparecimento, sem duplicatas). */
    fun extractAllKm(text: String): List<Double> {
        val seen = LinkedHashSet<Double>()
        val m = KM_PATTERN.matcher(text)
        while (m.find()) {
            val v = toDoubleOrNull(m.group(1)) ?: continue
            if (v > 0.0 && v < MAX_KM) seen.add(v)
        }
        return seen.toList()
    }

    /** Extrai a duração da viagem (não do trecho de embarque). */
    fun extractDurationMinutes(text: String): Int {
        val trip = extractTripBlocks(text).maxByOrNull { it.km }
        return trip?.minutes ?: extractBestDuration(text)
    }

    /** Extrai a nota do passageiro do texto. */
    fun extractRating(text: String): Double? = extractBestRating(text)

    /**
     * Logradouros como aparecem nos cartões: "Rua das Palmeiras, 120",
     * "Av. Paulista", "Aeroporto de Congonhas". O texto da tela chega numa
     * linha só (nós unidos por espaço), então a âncora é a palavra inicial.
     */
    private val STREET_PATTERN = Pattern.compile(
        """((?:rua|r\.|avenida|av\.?|alameda|travessa|pra[çc]a|rodovia|rod\.?|estrada|viela|largo)\s+[^·•|]{3,60})""",
        Pattern.CASE_INSENSITIVE
    )

    private val DESTINATION_LABELS = listOf("destino", "desembarque", "até o destino", "dropoff", "para ")
    private val PICKUP_LABELS = listOf("embarque", "origem", "pickup", "buscar", "chegar em")

    /**
     * Extrai (embarque, destino) do texto do cartão. Vazio quando o app da
     * plataforma não mostra o endereço — o card do MMRota então omite a linha.
     */
    fun extractAddresses(text: String): Pair<String, String> {
        if (text.isBlank()) return "" to ""
        var pickup = ""
        var dropoff = ""
        val matcher = STREET_PATTERN.matcher(text)
        // Avança a janela a partir do INÍCIO de cada endereço: o padrão pode
        // capturar 60 caracteres e engolir o endereço seguinte (era o que
        // fazia o destino desaparecer quando embarque e destino vinham juntos).
        var from = 0
        while (from < text.length && matcher.region(from, text.length).let { matcher.find() }) {
            from = matcher.start(1) + 1
            val raw = matcher.group(1) ?: continue
            val address = cleanAddress(raw)
            if (address.length < 5) continue
            // Vale o rótulo MAIS PRÓXIMO antes do logradouro: no cartão os dois
            // aparecem juntos ("Embarque: Av. X  Destino: Rua Y") e olhar só a
            // presença da palavra classificava os dois como embarque.
            val before = text.substring((matcher.start() - 40).coerceAtLeast(0), matcher.start())
                .lowercase()
            val pickupAt = PICKUP_LABELS.maxOfOrNull { before.lastIndexOf(it) } ?: -1
            val dropoffAt = DESTINATION_LABELS.maxOfOrNull { before.lastIndexOf(it) } ?: -1
            when {
                pickupAt > dropoffAt && pickup.isEmpty() -> pickup = address
                dropoffAt > pickupAt && dropoff.isEmpty() -> dropoff = address
                // Sem rótulo, um endereço solto no cartão é o destino (é o que
                // o motorista mais precisa ver para decidir).
                dropoff.isEmpty() -> dropoff = address
                pickup.isEmpty() -> pickup = address
            }
            if (pickup.isNotEmpty() && dropoff.isNotEmpty()) break
        }
        return pickup to dropoff
    }

    /**
     * Rótulos que encerram um endereço. Sem isso o trecho seguinte do cartão
     * entrava no mesmo campo ("Av. Paulista, 1000 Destino: Rua ... Aceitar").
     */
    private val ADDRESS_STOP = Regex(
        """\s(?:destino|embarque|origem|pickup|dropoff|aceitar|aceite|recusar|recuse|passageiro)\b.*""",
        RegexOption.IGNORE_CASE
    )

    /** Corta o endereço no primeiro ruído (métrica, rótulo seguinte, pontuação solta). */
    /** Ruído que encerra o endereço: métricas, parênteses e o “✕” do cartão. */
    private val ADDRESS_NOISE = Regex(
        """\s(?:✕|×|✗|\d+\s*(?:km|min|m\b|h\b)|\(|\d+,\d+|R\$)""",
        RegexOption.IGNORE_CASE
    )

    private fun cleanAddress(raw: String): String {
        var value = ADDRESS_STOP.replace(raw, "")
        ADDRESS_NOISE.find(value)?.let { value = value.substring(0, it.range.first) }
        return value.trim().trimEnd('.', ',', '·', '-', '—', ' ', '✕', '×', '✗').take(60)
    }

    /** Extrai o multiplicador de surto (1.0 quando não houver). */
    fun extractSurge(text: String): Double {
        for (pattern in SURGE_PATTERNS) {
            val matcher = pattern.matcher(text)
            while (matcher.find()) {
                val value = toDoubleOrNull(matcher.group(1) ?: "") ?: continue
                if (value in 1.0..10.0) return value
            }
        }
        return 1.0
    }

    /** Normaliza strings numéricas pt-BR/en-US para Double?. */
    fun toDoubleOrNull(raw: String): Double? = parseNumber(raw)

    /**
     * Pacotes dos apps de motorista, por prefixo.
     *
     * Correspondência por prefixo cobre variantes e sufixos de build
     * (ex.: `com.ubercab.driver.staging`). Prefixos mais específicos vêm antes.
     */
    private val PACKAGE_PLATFORMS: List<Pair<String, Platform>> = listOf(
        // Uber
        "com.ubercab.driver" to Platform.UBER,
        "com.ubercab.eats" to Platform.UBER,
        "com.ubercab" to Platform.UBER,
        // 99 (passageiro e motorista usam o mesmo prefixo)
        "com.taxis99" to Platform.NINETY_NINE,
        "br.com.taxis99" to Platform.NINETY_NINE,
        // inDrive
        "sinet.startup.indriver.driver" to Platform.IN_DRIVER,
        "sinet.startup.indriver" to Platform.IN_DRIVER,
        // Bolt
        "com.bolt.driver" to Platform.BOLT,
        "ee.mtakso.driver" to Platform.BOLT,
        // Cabify
        "com.cabify.driver" to Platform.CABIFY,
        "com.cabify" to Platform.CABIFY,
        // Máximo
        "br.com.maximo.driver" to Platform.MAXIMO,
        "com.maximo.driver" to Platform.MAXIMO,
        // Lyft
        "me.lyft.android" to Platform.LYFT,
        "com.lyft.android" to Platform.LYFT,
        // Teste local (fake platform)
        "com.example.fakeplatform.debug" to Platform.OTHER,
    )

    /** Pacotes monitorados pelo leitor (para log de diagnóstico). */
    fun monitoredPackages(): List<String> = PACKAGE_PLATFORMS.map { it.first }

    /**
     * Tenta identificar a plataforma pelo nome do pacote do app.
     */
    fun platformFor(packageName: String): Platform? {
        val pkg = packageName.lowercase()
        return PACKAGE_PLATFORMS.firstOrNull { (prefix, _) ->
            pkg == prefix || pkg.startsWith("$prefix.")
        }?.second
    }

    /**
     * Identifica a plataforma pelo texto da tela/OCR.
     * No OCR não temos o pacote; a marca costuma aparecer no cartão.
     */
    fun platformFromText(text: String): Platform? {
        val lower = text.lowercase()
        val brandPatterns = listOf(
            Platform.UBER to listOf("uber"),
            Platform.NINETY_NINE to listOf("99pop", "99 pop", "99app", "99 app", "99 driver", "99 motorista", "taxi 99", "99 táxi", "99 taxi"),
            Platform.IN_DRIVER to listOf("indrive", "in driver", "in-drive"),
            Platform.BOLT to listOf("bolt"),
            Platform.CABIFY to listOf("cabify"),
            Platform.MAXIMO to listOf("máximo", "maximo"),
            Platform.LYFT to listOf("lyft")
        )
        brandPatterns.forEach { (platform, keys) ->
            if (keys.any { lower.contains(it) }) return platform
        }
        // "99" isolado (com fronteira) é ambíguo com preços; só aceita com contexto.
        if (Regex("""\b99\b""").containsMatchIn(lower) &&
            (lower.contains("oferta") || lower.contains("corrida") || lower.contains("passageiro"))
        ) {
            return Platform.NINETY_NINE
        }
        return null
    }

    // ──────────────────────────────────────────────────────────────
    // Extração de campos com múltiplas estratégias
    // ──────────────────────────────────────────────────────────────

    fun parse(text: String, platform: Platform): RideOffer? {
        val earnings = extractBestEarnings(text) ?: return logNull("Sem valor monetário válido")
        if (earnings <= 0.0) return logNull("Ganho inválido: $earnings")

        // O cartão real mostra dois blocos: embarque "5 min (1,4 km)" e viagem
        // "26 min (9,8 km)". Usar o maior km como viagem e o menor como embarque
        // evita calcular o R$/hora sobre o trecho errado.
        val blocks = extractTripBlocks(text).sortedBy { it.km }
        val tripBlock = blocks.lastOrNull()
        val pickupBlock = if (blocks.size >= 2) blocks.first() else null

        val distanceKm = tripBlock?.km ?: extractBestDistance(text)
        val durationMinutes = tripBlock?.minutes ?: extractBestDuration(text)
        val pickupDistanceKm = pickupBlock?.km ?: extractPickupDistance(text) ?: 0.0
        val rating = extractBestRating(text)
        val surge = extractSurge(text)

        val lower = text.lowercase()
        val hasRideKeyword = RIDE_KEYWORDS.any { lower.contains(it) } ||
            lower.contains(platform.name.lowercase()) ||
            lower.contains(platform.label.lowercase())
        val hasAction = ACCEPT_KEYWORDS.any { lower.contains(it) } ||
            REJECT_KEYWORDS.any { lower.contains(it) }

        // Bônus promocional isolado (ex.: "+R$ 10,25" sem valor de corrida legítimo).
        // Se o texto tem +R$ mas TAMÉM tem outro valor monetário (ganho real), não rejeita:
        // ofertas reais do Uber incluem "R$ 12,01 ... +R$ 1,84 incluída".
        val hasPureBonus = BONUS_PREFIX_PATTERN.matcher(text).find()
        val hasRealCurrency = CURRENCY_PATTERNS.any { p -> p.matcher(text).find() } &&
            !BONUS_PREFIX_PATTERN.matcher(text).replaceAll("").trim().isEmpty()
        if (hasPureBonus && !hasRealCurrency) return logNull("Bônus promocional (+R$, rejeitado pelo parser")
        // Promoção/cupom com valor não é oferta, mesmo citando "viagem".
        val isPromo = PROMO_KEYWORDS.any { lower.contains(it) } &&
            distanceKm <= 0.0 && durationMinutes <= 0 && rating == null && !hasAction
        if (isPromo) return logNull("Texto promocional (cupom/crédito)")

        // O chamador já sabe que a origem é um app de motorista (filtro por pacote),
        // então basta valor + algum sinal de corrida. Exigir palavra-chave aqui
        // descartava o cartão de tarifa antecipada do Uber.
        if (distanceKm <= 0.0 && durationMinutes <= 0 && rating == null && !hasRideKeyword && !hasAction) {
            return logNull("Texto sem sinal de corrida (km/min/nota/palavra-chave/ação)")
        }
        // A tela da viagem já aceita tem os mesmos R$/km/min: sem esse veto, o
        // app reapresentava a viagem em andamento como se fosse oferta nova.
        if (isActiveTripScreen(text)) {
            return logNull("Tela de viagem em andamento — não é oferta")
        }
        // Oferta com distância zero ou inferior ao mínimo não é uma corrida real;
        // normalmente aparece em notificações promocionais quando o app está offline.
        if (distanceKm < MIN_KM) {
            return logNull("Distância desprezível (${"%.1f".format(distanceKm)}km, ${durationMinutes}min) — rejeitada pelo parser")
        }

        val (pickupAddress, dropoffAddress) = extractAddresses(text)

        val offer = RideOffer(
            id = UUID.randomUUID().toString(),
            platform = platform,
            distanceKm = distanceKm,
            estimatedDurationMinutes = durationMinutes,
            pickupLocation = pickupAddress,
            dropoffLocation = dropoffAddress,
            pickupAddress = pickupAddress,
            dropoffAddress = dropoffAddress,
            estimatedEarnings = earnings,
            passengerRating = rating ?: 0.0,
            passengerName = "",
            pickupDistanceKm = pickupDistanceKm,
            surgeMultiplier = surge,
            timestamp = System.currentTimeMillis()
        )

        val signals = signals(text)
        logI(
            "Oferta parseada: ${platform.id} R$ $earnings ${distanceKm}km ${durationMinutes}min " +
                "${rating?.let { "$it★" } ?: "sem nota"} pickup=${pickupDistanceKm}km surto=${surge}x " +
                "sinais(score=${signals.score}, ação=${signals.hasAction}, km=${signals.hasDistance}, " +
                "min=${signals.hasDuration}, nota=${signals.hasRating}, marca=${signals.hasBrand})"
        )
        return offer
    }

    private fun extractBestEarnings(text: String): Double? {
        for (pattern in CURRENCY_PATTERNS) {
            val matcher = pattern.matcher(text)
            while (matcher.find()) {
                val value = toDoubleOrNull(matcher.group(1)) ?: continue
                if (value in MIN_EARNINGS..MAX_EARNINGS) {
                    logI("Valor extraído: R$ $value (pattern: ${pattern.pattern()})")
                    return value
                }
            }
        }
        for (pattern in DOLLAR_SIGN_PATTERNS) {
            val matcher = pattern.matcher(text)
            while (matcher.find()) {
                val value = toDoubleOrNull(matcher.group(1)) ?: continue
                if (value in MIN_EARNINGS..MAX_EARNINGS) {
                    logI("Valor extraído: \$ $value (fallback pattern)")
                    return value
                }
            }
        }
        // Fallback genérico apenas quando existe símbolo monetário no texto.
        if (!hasCurrencySymbol(text)) return null
        val genericMatch = Pattern.compile("""(\d{1,5}[.,]\d{1,2})""").matcher(text)
        var lastValue: Double? = null
        while (genericMatch.find()) {
            val value = toDoubleOrNull(genericMatch.group(1)) ?: continue
            if (value in 1.0..5000.0) lastValue = value
        }
        if (lastValue != null) logW("Valor genérico capturado: R$ $lastValue")
        return lastValue
    }

    private fun hasCurrencySymbol(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("r\$") || lower.contains("\$")
    }

    private fun extractBestDistance(text: String): Double {
        var best = 0.0
        val m = KM_PATTERN.matcher(text)
        while (m.find()) {
            val v = toDoubleOrNull(m.group(1)) ?: continue
            if (v > best && v < MAX_KM) best = v
        }
        return best
    }

    private fun extractPickupDistance(text: String): Double? {
        for (pattern in PICKUP_KM_PATTERNS) {
            val matcher = pattern.matcher(text)
            if (matcher.find()) {
                return toDoubleOrNull(matcher.group(1))
            }
        }
        // Fallback: múltiplos valores de km — o menor é a distância de busca.
        val values = LinkedHashSet<Double>()
        val m = KM_PATTERN.matcher(text)
        while (m.find()) {
            val v = toDoubleOrNull(m.group(1)) ?: continue
            if (v > 0.0 && v < MAX_KM) values.add(v)
        }
        return if (values.size >= 2) values.minOrNull() else null
    }

    private fun extractBestDuration(text: String): Int {
        // "1h 30min" / "1h30m" primeiro, senão o primeiro "N min".
        var matcher = Pattern.compile("""(\d{1,2})\s*h\s*(\d{1,2})\s*(?:min|m)\b""", Pattern.CASE_INSENSITIVE).matcher(text)
        if (matcher.find()) {
            return (matcher.group(1).toIntOrNull() ?: 0) * 60 + (matcher.group(2).toIntOrNull() ?: 0)
        }
        matcher = Pattern.compile("""(\d{1,2})\s*h(\d{1,2})m\b""", Pattern.CASE_INSENSITIVE).matcher(text)
        if (matcher.find()) {
            return (matcher.group(1).toIntOrNull() ?: 0) * 60 + (matcher.group(2).toIntOrNull() ?: 0)
        }
        for (pattern in MINUTES_PATTERNS) {
            val m = pattern.matcher(text)
            if (m.find()) {
                return m.group(1).toIntOrNull() ?: 0
            }
        }
        return 0
    }

    private fun extractBestRating(text: String): Double? {
        for (pattern in RATING_PATTERNS) {
            val matcher = pattern.matcher(text)
            if (matcher.find()) {
                val value = toDoubleOrNull(matcher.group(1))
                if (value != null && value in 1.0..5.0) {
                    logI("Nota extraída: $value (pattern: ${pattern.pattern()})")
                    return value
                }
            }
        }
        return null
    }

    /**
     * Converte strings numéricas nos formatos pt-BR ("1.234,56") e en-US ("1234.56") para Double.
     */
    private fun parseNumber(raw: String): Double? {
        val cleaned = raw.trim().replace(" ", "")
        if (cleaned.isEmpty()) return null
        val hasComma = cleaned.contains(',')
        val normalized = if (hasComma) {
            cleaned.replace(".", "").replace(',', '.')
        } else {
            val lastDot = cleaned.lastIndexOf('.')
            val decimals = if (lastDot >= 0) cleaned.length - lastDot - 1 else 0
            // Três dígitos após o último ponto = separador de milhar; 1–2 = decimal.
            if (lastDot >= 0 && decimals == 3) cleaned.replace(".", "") else cleaned
        }
        return normalized.toDoubleOrNull()
    }

    // ── Log estruturado para diagnóstico em dispositivo ───────────

    private fun logI(msg: String) {
        try { android.util.Log.i("MMRotaParser", msg) } catch (_: Exception) {}
    }

    private fun logW(msg: String) {
        try { android.util.Log.w("MMRotaParser", msg) } catch (_: Exception) {}
    }

    /** Retorna null após escrever um aviso no log. */
    private fun logNull(msg: String): Nothing? {
        runCatching { android.util.Log.w("MMRotaParser", msg) }
        return null
    }

    // ── Constantes ─────────────────────────────────────────────────
    const val MIN_EARNINGS = 0.5
    const val MAX_EARNINGS = 10_000.0
    const val MAX_KM = 500.0
    /** Distância mínima para considerar como oferta de corrida real (km). */
    const val MIN_KM = 0.2
}
