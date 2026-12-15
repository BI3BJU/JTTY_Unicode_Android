package radio.ks3ckc.jttyaf.ui.components

import android.content.Context
import com.k1af.ft8af.GeneralVariables
import com.k1af.ft8af.MainViewModel
import com.k1af.ft8af.database.ControlMode
import com.k1af.ft8af.database.OperationBand
import com.k1af.ft8af.rigs.BaseRigOperation
import java.util.Locale

/** A selectable dial frequency in the Windows JTTY band list. */
data class JttyBandChoice(val hz: Long, val waveLength: String)

/** Frequencies used by the Windows JTTY mode (same values as the Windows build). */
val windowsJttyBands: List<JttyBandChoice> = listOf(
    JttyBandChoice(1_838_000L, "160m"),
    JttyBandChoice(3_575_000L, "80m"),
    JttyBandChoice(7_090_000L, "40m"),
    JttyBandChoice(10_140_000L, "30m"),
    JttyBandChoice(14_090_000L, "20m"),
    JttyBandChoice(18_100_000L, "17m"),
    JttyBandChoice(21_090_000L, "15m"),
    JttyBandChoice(24_920_000L, "12m"),
    JttyBandChoice(28_090_000L, "10m"),
)

/** `14.090` — the compact frequency label used by the operate-screen pill. */
fun formatMhz(hz: Long): String =
    String.format(Locale.US, "%.3f", hz / 1_000_000.0)

/** `1.838 000 MHz` — Windows' grouped-MHz rendering. */
fun formatWindowsMhz(hz: Long): String {
    val text = String.format(Locale.US, "%.6f", hz / 1_000_000.0)
    val parts = text.split('.')
    return if (parts.size == 2) {
        "${parts[0]}.${parts[1].take(3)} ${parts[1].drop(3)} MHz"
    } else {
        "$text MHz"
    }
}

/** `1.838 MHz (160m)` — simplified Windows JTTY list row. */
fun formatWindowsJttyBand(choice: JttyBandChoice): String =
    String.format(Locale.US, "%.3f MHz (%s)", choice.hz / 1_000_000.0, choice.waveLength)

/**
 * Session-only custom dial. Not persisted by design: restarting the app clears it.
 * Stored as an absolute frequency in Hz with up to three decimal MHz precision.
 */
object JttySessionCustomBand {
    var hz: Long? = null
}

/**
 * Select a dial frequency from the Windows JTTY list or the custom row. Built-in
 * values reuse the existing band-list selection path; a custom address is applied
 * directly and is never written to configuration storage.
 */
fun selectJttyBandHz(
    mainViewModel: MainViewModel, context: Context, hz: Long, isCustom: Boolean = false,
) {
    val existing = OperationBand.bandList.indexOfFirst { it.band == hz }
    if (!isCustom && existing >= 0) {
        selectBandIndex(mainViewModel, context, existing)
        return
    }

    val oldWaveLength = BaseRigOperation.getMeterFromFreq(GeneralVariables.band)
    GeneralVariables.bandListIndex = -1
    GeneralVariables.band = hz
    GeneralVariables.operatorChoseDial(hz)
    if (!isCustom) {
        mainViewModel.databaseOpr.writeConfig("bandFreq", hz.toString(), null)
    }
    val newWaveLength = BaseRigOperation.getMeterFromFreq(hz)
    mainViewModel.databaseOpr.getAllQSLCallsigns()
    GeneralVariables.mutableBandChange.postValue(-1)

    if (MainViewModel.shouldClearOnBandChange(
            GeneralVariables.clearOnBandModeChange, oldWaveLength, newWaveLength,
        )
    ) {
        mainViewModel.clearDecodes()
    }

    val cm = GeneralVariables.controlMode
    if (cm == ControlMode.CAT || cm == ControlMode.RTS || cm == ControlMode.DTR) {
        mainViewModel.setOperationBand()
    }
}
