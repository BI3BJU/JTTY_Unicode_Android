package radio.ks3ckc.jttyaf.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.k1af.ft8af.GeneralVariables
import com.k1af.ft8af.MainViewModel
import com.k1af.ft8af.R
import com.k1af.ft8af.database.ControlMode
import com.k1af.ft8af.database.OperationBand
import com.k1af.ft8af.rigs.BaseRigOperation
import radio.ks3ckc.jttyaf.theme.Accent
import radio.ks3ckc.jttyaf.theme.AccentSoft
import radio.ks3ckc.jttyaf.theme.BgSurface3
import radio.ks3ckc.jttyaf.theme.GeistMonoFamily
import radio.ks3ckc.jttyaf.theme.TextFaint
import radio.ks3ckc.jttyaf.theme.TextPrimary

/**
 * Applies a band selection (by index into [OperationBand.bandList]) to the app: updates
 * GeneralVariables, persists the new bandFreq in config, refreshes QSL callsigns, and
 * pushes the new frequency to the rig when CAT/RTS/DTR control is active.
 *
 * Shared between the Settings band picker and the TxStrip frequency picker.
 */
fun selectBandIndex(mainViewModel: MainViewModel, context: Context, index: Int) {
    // Compare the meter (wavelength) band, not the index — see shouldClearOnBandChange.
    val oldWaveLength = BaseRigOperation.getMeterFromFreq(GeneralVariables.band)
    GeneralVariables.bandListIndex = index
    GeneralVariables.band = OperationBand.getBandFreq(index)
    // An explicit operator choice: this is the dial the app asserts from now on, and the
    // one the reassert heartbeat re-sends — protected from being overwritten by rig
    // echoes until the rig confirms it. See RigDialTarget.
    GeneralVariables.operatorChoseDial(GeneralVariables.band)
    val newWaveLength = BaseRigOperation.getMeterFromFreq(GeneralVariables.band)
    mainViewModel.databaseOpr.writeConfig(
        "bandFreq", GeneralVariables.band.toString(), null,
    )
    mainViewModel.databaseOpr.getAllQSLCallsigns()
    // Notify observers (TxStrip pill, Settings band picker) so the UI updates
    // without waiting for a rig onFreqChanged round-trip.
    GeneralVariables.mutableBandChange.postValue(index)
    // The operator picked a new band — optionally clear the stale receive text so the
    // operate screen reflects the new band (tester request).
    if (MainViewModel.shouldClearOnBandChange(
            GeneralVariables.clearOnBandModeChange, oldWaveLength, newWaveLength,
        )
    ) {
        mainViewModel.clearDecodes()
    }

    // Per-band output level (issue #355): when enabled and this band has a
    // saved level that differs from the current one, restore it and tell the
    // operator where the change came from. Bands with no saved value keep the
    // current (global) level.
    val restoredLevel = radio.ks3ckc.jttyaf.restoredOutputLevelForBand(newWaveLength)
    if (restoredLevel != null) {
        GeneralVariables.volumePercent = restoredLevel / 100f
        GeneralVariables.mutableVolumePercent.postValue(restoredLevel / 100f)
        mainViewModel.databaseOpr.writeConfig("volumeValue", restoredLevel.toString(), null)
        mainViewModel.baseRig?.connector?.setRFVolume(restoredLevel)
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.per_band_volume_restored, restoredLevel, newWaveLength),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    val cm = GeneralVariables.controlMode
    val connected = mainViewModel.isRigConnected()
    android.util.Log.d(
        "FrequencyPicker",
        "bandSelect: index=$index, band=${GeneralVariables.band}, " +
            "controlMode=$cm, rigConnected=$connected",
    )
    try {
        val dir = context.getExternalFilesDir(null)
        if (dir != null) {
            val ts = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
                .format(java.util.Date())
            java.io.File(dir, "debug.log").appendText(
                "$ts bandSelect: index=$index, band=${GeneralVariables.band}, " +
                    "controlMode=$cm, rigConnected=$connected\n",
            )
        }
    } catch (_: Exception) {
    }

    if (cm == ControlMode.CAT || cm == ControlMode.RTS || cm == ControlMode.DTR) {
        mainViewModel.setOperationBand()
    }
}

/**
 * Windows-style JTTY band picker: one flat frequency list, plus a session-only custom
 * frequency input row at the top. The custom row accepts absolute MHz with at most three
 * decimal places and is applied with the IME Done (Enter) key; it is never persisted.
 */
@Composable
fun FrequencyPickerSheet(
    visible: Boolean,
    currentHz: Long,
    onDismiss: () -> Unit,
    onSelectHz: (Long, Boolean) -> Unit,
) {
    JttyAfBottomSheet(visible = visible, onDismiss = onDismiss) {
        var customHz by remember { mutableStateOf(JttySessionCustomBand.hz) }
        var input by remember { mutableStateOf("") }
        val inputPattern = remember { Regex("""^\d{0,3}(\.\d{0,3})?$""") }
        val submitPattern = remember { Regex("""^(\d{1,3})(?:\.(\d{0,3}))?$""") }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.freq_select_title),
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = GeistMonoFamily,
                letterSpacing = 0.06.sp,
                modifier = Modifier.padding(bottom = 12.dp),
            )

            if (customHz == null) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        if (inputPattern.matches(value)) input = value
                    },
                    singleLine = true,
                    label = { Text("MHz", color = TextFaint, fontSize = 11.sp) },
                    textStyle = TextStyle(
                        color = TextPrimary,
                        fontFamily = GeistMonoFamily,
                        fontSize = 13.sp,
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        val m = submitPattern.matchEntire(input)
                        if (m != null) {
                            val whole = m.groupValues[1].toLong()
                            val fractional = m.groupValues[2].padEnd(3, '0').toLong()
                            val hz = whole * 1_000_000L + fractional * 1_000L
                            if (hz > 0L) {
                                JttySessionCustomBand.hz = hz
                                customHz = hz
                                input = ""
                            }
                        }
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                val value = customHz!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (currentHz == value) AccentSoft else BgSurface3)
                        .clickable { onSelectHz(value, true) }
                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = String.format(Locale.US, "%.3f MHz", value / 1_000_000.0),
                        color = if (currentHz == value) Accent else TextPrimary,
                        fontFamily = GeistMonoFamily,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        JttySessionCustomBand.hz = null
                        customHz = null
                        input = ""
                    }) {
                        Text("×", color = TextFaint, fontSize = 16.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            windowsJttyBands.forEach { choice ->
                val selected = currentHz == choice.hz
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AccentSoft else BgSurface3)
                        .clickable { onSelectHz(choice.hz, false) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatWindowsJttyBand(choice),
                        color = if (selected) Accent else TextPrimary,
                        fontFamily = GeistMonoFamily,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Text("●", color = Accent, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
