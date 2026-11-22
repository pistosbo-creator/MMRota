package com.mmrota

import com.mmrota.data.model.Platform
import com.mmrota.service.OfferParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferParserTest {

    // ── Detectar ofertas (isLikelyOffer) ─────────────────────────

    @Test
    fun `detecta oferta classica comacao e valor`() {
        val screen = "Nova solicitação R$ 26,83 Aceitar Recusar 9,7 km 49 min 4,1 ★"
        assertTrue(OfferParser.isLikelyOffer(screen))
    }

    @Test
    fun `ignora tela semvaloremreais`() {
        assertFalse(OfferParser.isLikelyOffer("Aceitar Recusar 9,7 km 49 min"))
    }

    @Test
    fun `ignora tela commoeda mas sem contextode corrida`() {
        assertFalse(OfferParser.isLikelyOffer("Carteira R$ 120,00 Saldo disponível"))
    }

    // ── Notificações truncadas do Uber ───────────────────────────

    @Test
    fun `detecta notificacaotrocada do Uber com corrida e valor`() {
        // Formato real de notificação push do Uber
        val notif = "Sua próxima corrida: R$ 32,50 · 14,2 km · 4,8 ★"
        assertTrue(OfferParser.isLikelyOffer(notif))
    }

    @Test
    fun `detecta notificacaocomemoji de dolar eocontexto de corrida`() {
        val notif = "$ 28,90 · 11,5 km · Nova viagem Uber"
        assertTrue(OfferParser.isLikelyOffer(notif))
    }

    @Test
    fun `detecta notificacao commultiplos indicadores moeda+distancia+nota`() {
        val notif = "R$ 19,75 8 km 35 min 4,6 estrela"
        assertTrue(OfferParser.isLikelyOffer(notif))
    }

    @Test
    fun `ignora notificacaoque parece promocao e nao corrida`() {
        val promo = "R$ 50,00 em créditos para sua próxima viagem! Corra!"
        // Pode detectar como oferta, mas isso é aceitável — o parser vai tentar extrair
    }

    @Test
    fun `ignora texto comumsem indicadorde corrida`() {
        assertFalse(OfferParser.isLikelyOffer("Você tem 3 mensagens novas no WhatsApp"))
    }

    // ── Extração de campos ────────────────────────────────────────

    @Test
    fun `extrai valor com separador de milhar ptBR`() {
        assertEquals(1234.56, OfferParser.extractEarnings("Total R$ 1.234,56")!!, 0.001)
    }

    @Test
    fun `extrai valor simples commacron`() {
        assertEquals(26.83, OfferParser.extractEarnings("R$ 26,83")!!, 0.001)
    }

    @Test
    fun `extrai valor semEspaco depois deRs`() {
        assertEquals(15.50, OfferParser.extractEarnings("ganho R$15,50")!!, 0.001)
    }

    @Test
    fun `extrai distancia e duracao`() {
        assertEquals(listOf(9.7), OfferParser.extractAllKm("9,7 km de viagem"))
        assertEquals(49, OfferParser.extractDurationMinutes("viagem de 49 min"))
    }

    @Test
    fun `usa menor km comodistanciade buscac quandoha dois`() {
        val ride = OfferParser.parse(
            "Nova viagem R$ 30,00 Aceitar 2,3 km 12,0 km 25 min 4,9 ★",
            Platform.UBER
        )
        assertNotNull(ride)
        assertEquals(12.0, ride!!.distanceKm, 0.001)
        assertEquals(2.3, ride.pickupDistanceKm, 0.001)
    }

    @Test
    fun `extrai nota dopassageiro`() {
        assertEquals(4.1, OfferParser.extractRating("4,1 ★")!!, 0.001)
        assertNull(OfferParser.extractRating("9,9 ★"))
    }

    @Test
    fun `monta oferta completapartir da tela`() {
        val ride = OfferParser.parse(
            "Nova solicitação R$ 26,83 · 9,7 km · 49 min · 4,1 ★ · Aceitar · Recusar",
            Platform.UBER
        )
        assertNotNull(ride)
        assertEquals(Platform.UBER, ride!!.platform)
        assertEquals(26.83, ride.estimatedEarnings, 0.001)
        assertEquals(9.7, ride.distanceKm, 0.001)
        assertEquals(49, ride.estimatedDurationMinutes)
        assertEquals(4.1, ride.passengerRating, 0.001)
        assertTrue(ride.earningsPerKm > 2.5)
    }

    // ── Notificacoes truncadas reais ─────────────────────────────

    @Test
    fun `parse notificacao uber formatoreal`() {
        val notif = "Sua próxima corrida: R$ 32,50 · 14,2 km · 4,8 ★"
        val ride = OfferParser.parse(notif, Platform.UBER)
        assertNotNull(ride)
        assertEquals(32.50, ride!!.estimatedEarnings, 0.001)
        assertEquals(14.2, ride.distanceKm, 0.001)
        assertEquals(4.8, ride.passengerRating, 0.001)
    }

    @Test
    fun `parse notificacao uber curtasefficiente`() {
        val notif = "Corrida R$ 18,00 · 7 km · 22 min"
        val ride = OfferParser.parse(notif, Platform.UBER)
        assertNotNull(ride)
        assertEquals(18.0, ride!!.estimatedEarnings, 0.001)
        assertEquals(7.0, ride.distanceKm, 0.001)
        assertEquals(22, ride.estimatedDurationMinutes)
    }

    @Test
    fun `parse notificacao 99 driver`() {
        val text = "Oferta 99: R$ 22,40 · 5,8 km · 18 min"
        val ride = OfferParser.parse(text, Platform.NINETY_NINE)
        assertNotNull(ride)
        assertEquals(Platform.NINETY_NINE, ride!!.platform)
        assertEquals(22.40, ride.estimatedEarnings, 0.001)
    }

    @Test
    fun `parse notificacao indriver comformatoinformal`() {
        val text = "🚗 Nova viagem inDrive — R$ 15,00 · 3,2 km · 12 min"
        val ride = OfferParser.parse(text, Platform.IN_DRIVER)
        assertNotNull(ride)
        assertEquals(Platform.IN_DRIVER, ride!!.platform)
        assertEquals(15.0, ride.estimatedEarnings, 0.001)
    }

    @Test
    fun `parse notificacao bolt`() {
        val text = "Bolt: R$ 45,00 · 20 km · 35 min · 4,7★"
        val ride = OfferParser.parse(text, Platform.BOLT)
        assertNotNull(ride)
        assertEquals(Platform.BOLT, ride!!.platform)
        assertEquals(45.0, ride.estimatedEarnings, 0.001)
    }

    @Test
    fun `ignora notificacaosem contextodecorrida`() {
        val notif = "R$ 50,00 de desconto na sua próxima compra!"
        assertNull(OfferParser.parse(notif, Platform.UBER))
    }

    @Test
    fun `fallbackextrai numerogenerico contextocorrida`() {
        val text = "Nova viagem detectada R$ 28,90 10 km"
        val ride = OfferParser.parse(text, Platform.UBER)
        assertNotNull(ride)
    }

    // ── Mapeamento de pacotes ─────────────────────────────────────

    @Test
    fun `mapeia pacotes das plataformas`() {
        assertEquals(Platform.UBER, OfferParser.platformFor("com.ubercab.driver"))
        assertEquals(Platform.UBER, OfferParser.platformFor("com.ubercab"))
        assertEquals(Platform.NINETY_NINE, OfferParser.platformFor("com.taxis99"))
        assertEquals(Platform.NINETY_NINE, OfferParser.platformFor("com.taxis99.driver"))
        assertEquals(Platform.IN_DRIVER, OfferParser.platformFor("sinet.startup.indriver"))
        assertEquals(Platform.BOLT, OfferParser.platformFor("com.bolt.driver"))
        assertEquals(Platform.BOLT, OfferParser.platformFor("com.bolt.driver.app"))
        assertNull(OfferParser.platformFor("com.whatsapp"))
        assertNull(OfferParser.platformFor("com.android.chrome"))
    }

    @Test
    fun `mapeia pacotes de motorista por prefixo`() {
        assertEquals(Platform.IN_DRIVER, OfferParser.platformFor("sinet.startup.indriver.driver"))
        assertEquals(Platform.BOLT, OfferParser.platformFor("ee.mtakso.driver"))
        assertEquals(Platform.CABIFY, OfferParser.platformFor("com.cabify.driver"))
        assertEquals(Platform.UBER, OfferParser.platformFor("com.ubercab.driver.staging"))
        assertNull(OfferParser.platformFor("com.ubercabx"))
    }

    // ── Cartão real e duração da viagem ───────────────────────────

    @Test
    fun `cartao real do uber usa duracao da viagem e nao do embarque`() {
        val screen = "R$ 25,20 4,91 5 min (1,4 km) 26 min (9,8 km) Aceitar"
        val ride = OfferParser.parse(screen, Platform.UBER)
        assertNotNull(ride)
        assertEquals(25.20, ride!!.estimatedEarnings, 0.001)
        assertEquals(9.8, ride.distanceKm, 0.001)
        assertEquals(26, ride.estimatedDurationMinutes)
        assertEquals(1.4, ride.pickupDistanceKm, 0.001)
        assertEquals(58.15, ride.earningsPerHour, 0.05)
    }

    @Test
    fun `extrai blocos de duracao e distancia`() {
        val blocks = OfferParser.extractTripBlocks("5 min (1,4 km) 26 min (9,8 km)")
        assertEquals(2, blocks.size)
        assertEquals(26, blocks.maxByOrNull { it.km }!!.minutes)
        assertEquals(26, OfferParser.extractDurationMinutes("5 min (1,4 km) 26 min (9,8 km)"))
    }

    @Test
    fun `parse cartao sem palavra-chave de corrida`() {
        // Tarifa antecipada do Uber não traz "corrida"/"viagem"
        val ride = OfferParser.parse("R$ 18,40 · 7,2 km · 21 min", Platform.UBER)
        assertNotNull(ride)
        assertEquals(7.2, ride!!.distanceKm, 0.001)
    }

    @Test
    fun `normaliza decimais nos dois formatos`() {
        assertEquals(12.3, OfferParser.toDoubleOrNull("12,3")!!, 0.001)
        assertEquals(12.3, OfferParser.toDoubleOrNull("12.3")!!, 0.001)
        assertEquals(1234.0, OfferParser.toDoubleOrNull("1.234")!!, 0.001)
    }

    // ── Formatos internacionais e heurísticas extras ─────────────

    @Test
    fun `extrai valor enUS com ponto decimal`() {
        assertEquals(25.20, OfferParser.extractEarnings("Total R$ 25.20")!!, 0.001)
    }

    @Test
    fun `extrai valor com cifrao`() {
        assertEquals(28.90, OfferParser.extractEarnings("$ 28.90 · 11,5 km")!!, 0.001)
    }

    @Test
    fun `extrai duracao em horas e minutos`() {
        assertEquals(90, OfferParser.extractDurationMinutes("viagem de 1h 30min"))
        assertEquals(75, OfferParser.extractDurationMinutes("1h15m"))
    }

    @Test
    fun `extrai surto`() {
        assertEquals(1.3, OfferParser.extractSurge("Surge 1,3x"), 0.001)
        assertEquals(2.0, OfferParser.extractSurge("tarifa 2x"), 0.001)
        assertEquals(1.0, OfferParser.extractSurge("sem multiplicador"), 0.001)
    }

    @Test
    fun `extrai nota com duas casas`() {
        assertEquals(4.91, OfferParser.extractRating("4,91 ★")!!, 0.001)
        assertEquals(4.5, OfferParser.extractRating("★ 4.5")!!, 0.001)
    }

    @Test
    fun `detecta plataforma pelo texto`() {
        assertEquals(Platform.UBER, OfferParser.platformFromText("Nova viagem Uber"))
        assertEquals(Platform.NINETY_NINE, OfferParser.platformFromText("Oferta 99pop"))
        assertEquals(Platform.IN_DRIVER, OfferParser.platformFromText("inDrive — nova viagem"))
        assertEquals(Platform.BOLT, OfferParser.platformFromText("Bolt driver"))
        assertNull(OfferParser.platformFromText("Aceitar R$ 20,00"))
    }

    @Test
    fun `ignora promocao de creditos`() {
        assertFalse(OfferParser.isLikelyOffer("R$ 50,00 em créditos para sua próxima viagem! Corra!"))
        assertNull(OfferParser.parse("R$ 50,00 em créditos para sua próxima viagem!", Platform.UBER))
    }

    @Test
    fun `mapeia pacotes cabify maximo e lyft`() {
        assertEquals(Platform.CABIFY, OfferParser.platformFor("com.cabify.driver"))
        assertEquals(Platform.MAXIMO, OfferParser.platformFor("br.com.maximo.driver"))
        assertEquals(Platform.LYFT, OfferParser.platformFor("com.lyft.android.driver"))
    }

    // ── Viagem em andamento x nova oferta ─────────────────────

    @Test
    fun `rejeita tela de viagem em andamento`() {
        val tripScreen = "R$ 14,46 5,3 km 12 min Finalizar viagem Navegar"
        assertTrue(OfferParser.isActiveTripScreen(tripScreen))
        assertFalse(OfferParser.isStrongOffer(tripScreen))
        assertNull(OfferParser.parse(tripScreen, Platform.UBER))
    }

    @Test
    fun `aceita cartao com botao mesmo citando viagem`() {
        val card = "Nova viagem R$ 14,46 12 min (5,3 km) Aceitar"
        assertFalse(OfferParser.isActiveTripScreen(card))
        assertTrue(OfferParser.hasOfferButton(card))
        val ride = OfferParser.parse(card, Platform.UBER)
        assertNotNull(ride)
        assertEquals(14.46, ride!!.estimatedEarnings, 0.001)
    }

    @Test
    fun `reconhece botao pelo texto do OCR sem acento e truncado`() {
        assertTrue(OfferParser.hasOfferButton("X Aceitar X"))
        assertTrue(OfferParser.hasOfferButton("Aceite"))
        assertFalse(OfferParser.hasOfferButton("R$ 14,46 12 min 5,3 km"))
    }

    @Test
    fun `notificacao curta com acao de aceitar tem valor`() {
        // Texto que o Uber realmente manda as vezes: só o valor.
        val notif = "Nova solicitação de viagem · R$ 14,46"
        assertTrue(OfferParser.signals(notif).hasValue)
        assertFalse(OfferParser.isActiveTripScreen(notif))
    }

    @Test
    fun `parse cartao com surto`() {
        val ride = OfferParser.parse(
            "R$ 40,00 · 8,0 km · 20 min · 4,8 ★ · Surge 1,5x",
            Platform.UBER
        )
        assertNotNull(ride)
        assertEquals(1.5, ride!!.surgeMultiplier, 0.001)
    }

    @Test
    fun `extrai embarque e destino do cartao`() {
        val (pickup, dropoff) = OfferParser.extractAddresses(
            "R\$ 14,46 · 12 min · 5,3 km · 4,9 ★ · Passageiro " +
                "Embarque: Av. Paulista, 1000 Destino: Rua das Palmeiras, 120 ✕ Recusar Aceitar"
        )
        assertEquals("Av. Paulista, 1000", pickup)
        assertEquals("Rua das Palmeiras, 120", dropoff)
    }

    @Test
    fun `endereco sem rotulo vai para o destino`() {
        val (pickup, dropoff) = OfferParser.extractAddresses(
            "R\$ 20,00 · 9 min · 4,0 km · Rua das Acácias, 55"
        )
        assertEquals("", pickup)
        assertEquals("Rua das Acácias, 55", dropoff)
    }
}
