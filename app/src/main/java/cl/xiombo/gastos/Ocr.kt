package cl.xiombo.gastos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.LocalDate

/** Copia la imagen achicada y derecha a la carpeta de boletas. */
fun guardarFoto(context: Context, uri: Uri, carpeta: File): File {
    val temporal = File(context.cacheDir, "entrada")
    context.contentResolver.openInputStream(uri)!!.use { entrada -> temporal.outputStream().use { entrada.copyTo(it) } }
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(temporal.path, medidas)
    var muestra = 1
    while (maxOf(medidas.outWidth, medidas.outHeight) / muestra > 2400) muestra *= 2
    val original = BitmapFactory.decodeFile(temporal.path, BitmapFactory.Options().apply { inSampleSize = muestra })
        ?: error("No es una imagen")
    val grados = when (ExifInterface(temporal.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    val derecha = Bitmap.createBitmap(original, 0, 0, original.width, original.height, Matrix().apply { postRotate(grados) }, true)
    val destino = File(carpeta, nuevoId() + ".jpg")
    destino.outputStream().use { derecha.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    temporal.delete()
    return destino
}

data class Lectura(val montos: List<Long>, val comercio: String, val fecha: String)

fun leerBoleta(foto: File, listo: (Lectura?) -> Unit) {
    val bitmap = BitmapFactory.decodeFile(foto.path) ?: return listo(null)
    val lector = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    lector.process(InputImage.fromBitmap(bitmap, 0))
        .addOnSuccessListener { listo(interpretar(it.text)) }
        .addOnFailureListener { listo(null) }
        .addOnCompleteListener { lector.close() }
}

private val MONTO = Regex("""(\$\s*)?(?<![\d.,-])(\d{1,3}(?:[.,]\d{3})+|\d{3,7})(?![\d.,]*\d|-)""")
private val FECHA = Regex("""\b(\d{1,2})[/\-.](\d{1,2})[/\-.](20\d{2}|\d{2})\b""")

/** Propone montos: primero los de la línea TOTAL y después los demás con $ o separador de miles. */
fun interpretar(texto: String): Lectura {
    val lineas = texto.lines().map { it.trim() }.filter { it.isNotEmpty() }
    fun montos(linea: String, sueltos: Boolean) = MONTO.findAll(linea)
        .filter { sueltos || it.groupValues[1].isNotEmpty() || it.groupValues[2].any { c -> c == '.' || c == ',' } }
        .map { numero(it.groupValues[2]) }.filter { it in 1..99_999_999 }.toList()

    val delTotal = lineas.indices
        .filter { val l = lineas[it].uppercase(); "TOTAL" in l && "SUBTOTAL" !in l && "SUB TOTAL" !in l }
        .flatMap { i -> montos(lineas[i], true).ifEmpty { lineas.getOrNull(i + 1)?.let { montos(it, true) } ?: emptyList() } }
    val resto = lineas.filter { "RUT" !in it.uppercase() }.flatMap { montos(it, false) }.sortedDescending()

    val fecha = FECHA.find(texto)?.let { m ->
        val (d, mes, a) = m.destructured
        runCatching { LocalDate.of(if (a.length == 2) 2000 + a.toInt() else a.toInt(), mes.toInt(), d.toInt()).toString() }.getOrNull()
    } ?: ""
    val comercio = lineas.firstOrNull { l -> l.count { it.isLetter() } >= 3 && "BOLETA" !in l.uppercase() && "RUT" !in l.uppercase() } ?: ""
    return Lectura((delTotal.sortedDescending() + resto).distinct().take(5), comercio.take(40), fecha)
}
