package app.lubemate.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols

/*
 * Campos de valores com vírgula automática, como numa caixa registadora:
 * guarda-se só a sequência de algarismos e a vírgula é colocada a `decimals` casas do fim.
 * Ex.: com 2 casas, escrever 2 2 2 3 mostra 22,23.
 */

private val sep: Char get() = DecimalFormatSymbols.getInstance().decimalSeparator

/** Algarismos -> texto com vírgula ("2223", 2) -> "22,23". */
fun formatDigits(digits: String, decimals: Int): String {
    if (digits.isEmpty()) return ""
    val p = digits.padStart(decimals + 1, '0')
    return p.dropLast(decimals) + sep + p.takeLast(decimals)
}

/** Algarismos -> valor ("2223", 2) -> 22.23; vazio -> null. */
fun digitsValue(digits: String, decimals: Int): Double? =
    digits.toLongOrNull()?.let { BigDecimal.valueOf(it, decimals).toDouble() }

/** Valor -> algarismos (22.23, 2) -> "2223"; zero ou nulo -> "". */
fun toDigits(value: Double?, decimals: Int): String {
    if (value == null || value <= 0.0) return ""
    return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).unscaledValue().toString()
}

private class DecimalTransformation(val decimals: Int) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val out = formatDigits(text.text, decimals)
        // O cursor fica sempre no fim: os algarismos entram pela direita.
        return TransformedText(AnnotatedString(out), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = out.length
            override fun transformedToOriginal(offset: Int) = text.length
        })
    }
}

@Composable
fun DecimalField(
    digits: String,
    onDigits: (String) -> Unit,
    decimals: Int,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    shape: Shape,
    textStyle: TextStyle? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = TextFieldValue(digits, selection = TextRange(digits.length)),
        onValueChange = { v -> onDigits(v.text.filter(Char::isDigit).trimStart('0').take(10)) },
        label = { Text(label) },
        placeholder = { Text("0" + sep + "0".repeat(decimals)) },
        suffix = suffix?.let { { Text(it) } },
        visualTransformation = DecimalTransformation(decimals),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true, shape = shape, modifier = modifier,
        textStyle = textStyle ?: androidx.compose.material3.LocalTextStyle.current,
        supportingText = supportingText,
        isError = isError,
    )
}
