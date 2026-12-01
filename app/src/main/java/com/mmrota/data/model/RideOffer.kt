package com.mmrota.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.Locale

@Entity(tableName = "ride_offers")
@Serializable
data class RideOffer(
    @PrimaryKey val id: String = "",
    val platform: Platform,
    val distanceKm: Double,
    val estimatedDurationMinutes: Int,
    val pickupLocation: String,
    val dropoffLocation: String,
    val estimatedEarnings: Double,
    val passengerRating: Double,
    val passengerName: String,
    val pickupDistanceKm: Double = 0.0,
    val surgeMultiplier: Double = 1.0,
    val timestamp: Long = System.currentTimeMillis(),
    /** Endereço/rua do embarque quando o cartão da plataforma mostra. */
    val pickupAddress: String = "",
    /** Endereço/rua do destino quando o cartão da plataforma mostra. */
    val dropoffAddress: String = "",
    /**
     * O que o motorista fez no app da plataforma — o MMRota só observa, nunca
     * responde por ele. Ver [RideOutcome].
     */
    val outcome: String = RideOutcome.PENDING,
    /** Quando a decisão foi observada (0 = ainda não decidida). */
    val decidedAt: Long = 0L,
    /** Tempo entre o card aparecer e a decisão (ms). */
    val decisionLatencyMs: Long = 0L,
    val isAccepted: Boolean = false,
    val isRejected: Boolean = false,
    val autoRejected: Boolean = false,
    val rejectionReason: String? = null,
    val netProfit: Double = 0.0,
    val costPerKm: Double = 0.0,
    val operationalCosts: Double = 0.0
) {
    /** R$/km considerando deslocamento até o embarque + viagem. */
    val earningsPerKm: Double
        get() = if (totalDistanceKm > 0) estimatedEarnings / totalDistanceKm else 0.0

    val earningsPerHour: Double
        get() = if (estimatedDurationMinutes > 0) (estimatedEarnings / estimatedDurationMinutes) * 60 else 0.0

    val profitabilityLevel: ProfitabilityLevel
        get() {
            val profitMargin = if (estimatedEarnings > 0) netProfit / estimatedEarnings else 0.0
            return when {
                profitMargin >= 0.3 -> ProfitabilityLevel.HIGH
                profitMargin >= 0.15 -> ProfitabilityLevel.MEDIUM
                profitMargin >= 0.0 -> ProfitabilityLevel.LOW
                else -> ProfitabilityLevel.LOSS
            }
        }

    // App é pt-BR: fixa o locale para o separador decimal não virar ponto
    // quando o aparelho está em outro idioma (mostrava "R$ 18.50").
    private val br: Locale
        get() = Locale("pt", "BR")

    val formattedDistance: String
        get() = String.format(br, "%.1f km", distanceKm)

    val formattedDuration: String
        get() = "$estimatedDurationMinutes min"

    val formattedEarnings: String
        get() = String.format(br, "R$ %.2f", estimatedEarnings)

    val formattedNetProfit: String
        get() = String.format(br, "R$ %.2f", netProfit)

    val formattedEarningsPerKm: String
        get() = String.format(br, "R$ %.2f/km", earningsPerKm)

    val formattedEarningsPerHour: String
        get() = String.format(br, "R$ %.2f/h", earningsPerHour)

    val formattedPassengerRating: String
        get() = String.format(br, "%.1f ★", passengerRating)

    /** Distância total rodada: buscar o passageiro + a viagem em si. */
    val totalDistanceKm: Double
        get() = distanceKm + pickupDistanceKm.coerceAtLeast(0.0)

    /** R$ por km considerando também o trecho até o embarque. */
    val earningsPerTotalKm: Double
        get() = if (totalDistanceKm > 0) estimatedEarnings / totalDistanceKm else 0.0

    val formattedEarningsPerTotalKm: String
        get() = String.format(br, "R$ %.2f/km", earningsPerTotalKm)

    val isDecided: Boolean
        get() = outcome != RideOutcome.PENDING

    val outcomeLabel: String
        get() = when (outcome) {
            RideOutcome.ACCEPTED -> "Aceita"
            RideOutcome.REJECTED -> "Recusada"
            RideOutcome.EXPIRED -> "Perdida"
            else -> "Sem resposta"
        }
}

/** Resultado observado da decisão do motorista no app da plataforma. */
object RideOutcome {
    /** Oferta exibida, o motorista ainda não decidiu. */
    const val PENDING = "pendente"
    /** Ele aceitou no app da plataforma. */
    const val ACCEPTED = "aceita"
    /** Ele recusou no app da plataforma. */
    const val REJECTED = "recusada"
    /** O card sumiu sem decisão observada (deixou expirar). */
    const val EXPIRED = "perdida"
}

@Serializable(with = PlatformSerializer::class)
enum class Platform(val id: String, val label: String, val color: Int, val icon: String) {
    UBER("uber", "Uber", 0xFF000000.toInt(), "uber"),
    NINETY_NINE("99", "99", 0xFFFF6B00.toInt(), "99"),
    IN_DRIVER("indriver", "inDrive", 0xFF00BFFF.toInt(), "indriver"),
    BOLT("bolt", "Bolt", 0xFF00D4AA.toInt(), "bolt"),
    LYFT("lyft", "Lyft", 0xFFFF00BF.toInt(), "lyft"),
    CABIFY("cabify", "Cabify", 0xFF6C5CE7.toInt(), "cabify"),
    MAXIMO("maximo", "Máximo", 0xFF00CEC9.toInt(), "maximo"),
    OTHER("other", "Outro", 0xFF74B9FF.toInt(), "other");

    companion object {
        fun fromString(value: String): Platform {
            return entries.firstOrNull { it.id == value.trim().lowercase() } ?: OTHER
        }
    }
}

object PlatformSerializer : KSerializer<Platform> {
    override val descriptor = PrimitiveSerialDescriptor("Platform", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Platform) {
        encoder.encodeString(value.id)
    }

    override fun deserialize(decoder: Decoder): Platform {
        return Platform.fromString(decoder.decodeString())
    }
}

enum class ProfitabilityLevel(val color: Int, val label: String, val description: String) {
    HIGH(0xFF00B894.toInt(), "Excelente", "Lucro alto, aceite sem hesitar"),
    MEDIUM(0xFF00CEC9.toInt(), "Bom", "Lucro razoável, considere aceitar"),
    LOW(0xFFFDCB6E.toInt(), "Baixo", "Lucro baixo, avalie se vale a pena"),
    LOSS(0xFFE17055.toInt(), "Prejuízo", "Provavelmente prejuízo, recomenda-se recusar");
}

enum class RejectionReason(val label: String, val isAuto: Boolean = false) {
    LOW_EARNINGS_PER_KM("Ganho por km abaixo do mínimo"),
    LOW_EARNINGS_PER_HOUR("Ganho por hora abaixo do mínimo"),
    LOW_PASSENGER_RATING("Nota do passageiro baixa"),
    LOW_NET_PROFIT("Lucro líquido negativo ou muito baixo"),
    LONG_DISTANCE_PICKUP("Distância de busca muito longa"),
    UNFAVORABLE_SURGE("Multiplicador de surto desfavorável"),
    MANUAL_REJECTION("Recusa manual", false),
    AUTO_REJECT_FILTER("Recusa automática por filtro", true),
    PLATFORM_PAUSED("Plataforma pausada", true);
}
