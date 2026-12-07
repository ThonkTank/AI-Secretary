package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import java.math.BigDecimal
import java.math.RoundingMode

enum class FlowWaitUnit(val millis: Long) {
    MINUTES(60_000L),
    HOURS(3_600_000L),
    DAYS(86_400_000L),
}

/** Raw step-form input; parsing happens only when the complete form is submitted. */
data class FlowWaitInput(
    val amountText: String,
    val unit: FlowWaitUnit,
    val askOnStart: Boolean,
) {
    fun toPolicy(previous: FlowDelayPolicy? = null): FlowDelayPolicy {
        val duration = BigDecimal(amountText.replace(',', '.'))
            .multiply(BigDecimal.valueOf(unit.millis))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
        if (previous != null && previous.proposedDelayMillis() == duration &&
            (previous.mode == FlowDelayPolicy.Mode.REMEMBER_LAST) == askOnStart) {
            return previous
        }
        return if (askOnStart) FlowDelayPolicy.rememberLast(duration) else FlowDelayPolicy.fixed(duration)
    }

    companion object {
        fun fromPolicy(policy: FlowDelayPolicy): FlowWaitInput {
            val millis = policy.proposedDelayMillis()
            val unit = when {
                millis > 0 && millis % FlowWaitUnit.DAYS.millis == 0L -> FlowWaitUnit.DAYS
                millis > 0 && millis % FlowWaitUnit.HOURS.millis == 0L -> FlowWaitUnit.HOURS
                else -> FlowWaitUnit.MINUTES
            }
            val amount = BigDecimal.valueOf(millis)
                .divide(BigDecimal.valueOf(unit.millis), 9, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
            return FlowWaitInput(amount, unit, policy.mode == FlowDelayPolicy.Mode.REMEMBER_LAST)
        }
    }
}
