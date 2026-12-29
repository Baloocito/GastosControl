package cl.xiombo.gastos

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlin.math.abs

val PROPOSITOS = listOf("gastos" to "Para gastar", "ahorro" to "Ahorro", "inversion" to "Colocado", "credito" to "Crédito / deuda")
val CATEGORIAS = listOf("Comida", "Supermercado", "Transporte", "Arriendo/Casa", "Servicios", "Salud", "Ropa", "Ocio",
    "Tecnología", "Suscripciones", "Depósito a persona", "Trabajo/Negocio", "Sueldo", "Otros", "Gasto invisible")

fun nuevoId(): String = UUID.randomUUID().toString()
fun clp(n: Long): String = (if (n < 0) "-$" else "$") + "%,d".format(abs(n)).replace(',', '.')
fun numero(s: String): Long {
    val n = s.filter { it.isDigit() }.take(12).toLongOrNull() ?: 0L
    return if (s.trim().startsWith("-")) -n else n
}

data class Cuenta(val id: String, val nombre: String, val proposito: String, val inicial: Long, val minimo: Long)

/** tipo: gasto, ingreso, mover o ajuste. El ajuste lleva signo; los demás son positivos. */
data class Mov(
    val id: String, val tipo: String, val monto: Long, val fecha: String, val cuenta: String,
    val destino: String = "", val quien: String = "", val categoria: String = "Otros",
    val nota: String = "", val foto: String = "", val fijo: String = "", val periodo: String = ""
)

data class Fijo(val id: String, val nombre: String, val tipo: String, val monto: Long, val dia: Int, val categoria: String, val cuenta: String)

data class Datos(val cuentas: List<Cuenta> = emptyList(), val movs: List<Mov> = emptyList(), val fijos: List<Fijo> = emptyList()) {
    fun saldo(c: Cuenta): Long = c.inicial + movs.sumOf { m ->
        when {
            m.tipo == "mover" && m.destino == c.id -> m.monto
            m.cuenta != c.id -> 0L
            m.tipo == "ingreso" || m.tipo == "ajuste" -> m.monto
            else -> -m.monto
        }
    }
    fun suma(proposito: String) = cuentas.filter { it.proposito == proposito }.sumOf { saldo(it) }
    fun delMes(mes: YearMonth) = movs.filter { it.fecha.startsWith(mes.toString()) }
    fun gastado(mes: YearMonth): Map<String, Long> {
        val r = mutableMapOf<String, Long>()
        for (m in delMes(mes)) {
            if (m.tipo == "gasto") r[m.categoria] = (r[m.categoria] ?: 0L) + m.monto
            if (m.tipo == "ajuste" && m.monto < 0) r["Gasto invisible"] = (r["Gasto invisible"] ?: 0L) - m.monto
        }
        return r
    }
    fun pagado(f: Fijo, mes: YearMonth) = movs.any { it.fijo == f.id && it.periodo == mes.toString() }
    fun libre(): Long {
        val mes = YearMonth.from(LocalDate.now())
        return suma("gastos") - fijos.filter { it.tipo == "gasto" && !pagado(it, mes) }.sumOf { it.monto }
    }
    fun nombre(id: String) = cuentas.firstOrNull { it.id == id }?.nombre ?: "cuenta borrada"
    fun alertas(): List<String> {
        val r = mutableListOf<String>()
        val mes = YearMonth.from(LocalDate.now())
        cuentas.filter { it.minimo > 0 && saldo(it) < it.minimo }.forEach { r += "${it.nombre} está bajo tu mínimo de ${clp(it.minimo)}" }
        val antes = (1L..3L).map { gastado(mes.minusMonths(it)) }.filter { it.isNotEmpty() }
        if (antes.isNotEmpty()) gastado(mes).forEach { (cat, v) ->
            val prom = antes.sumOf { it[cat] ?: 0L } / antes.size
            if (prom > 0 && v * 10 > prom * 13) r += "$cat: llevas ${clp(v)} y tu promedio es ${clp(prom)}"
        }
        if (libre() < 0) r += "Los fijos pendientes superan lo que tienes para gastar"
        return r
    }

    fun aJson(): String = JSONObject()
        .put("cuentas", JSONArray(cuentas.map {
            JSONObject().put("id", it.id).put("nombre", it.nombre).put("proposito", it.proposito).put("inicial", it.inicial).put("minimo", it.minimo)
        }))
        .put("movs", JSONArray(movs.map {
            JSONObject().put("id", it.id).put("tipo", it.tipo).put("monto", it.monto).put("fecha", it.fecha).put("cuenta", it.cuenta)
                .put("destino", it.destino).put("quien", it.quien).put("categoria", it.categoria).put("nota", it.nota)
                .put("foto", it.foto).put("fijo", it.fijo).put("periodo", it.periodo)
        }))
        .put("fijos", JSONArray(fijos.map {
            JSONObject().put("id", it.id).put("nombre", it.nombre).put("tipo", it.tipo).put("monto", it.monto).put("dia", it.dia)
                .put("categoria", it.categoria).put("cuenta", it.cuenta)
        }))
        .toString()

    fun csv(): String {
        fun q(s: String): String {
            val seguro = if (s.isNotEmpty() && s[0] in "=+@") "'$s" else s
            return "\"" + seguro.replace("\"", "\"\"") + "\""
        }
        val filas = movs.sortedByDescending { it.fecha }.map { m ->
            listOf(m.fecha, m.tipo, m.monto.toString(), m.quien, m.categoria, nombre(m.cuenta),
                if (m.tipo == "mover") nombre(m.destino) else "", m.nota).joinToString(";") { q(it) }
        }
        return "\uFEFFfecha;tipo;monto;quien;categoria;cuenta;hacia;nota\r\n" + filas.joinToString("\r\n")
    }

    companion object {
        private fun <T> lista(a: JSONArray, f: (JSONObject) -> T) = (0 until a.length()).map { f(a.getJSONObject(it)) }
        fun deJson(texto: String): Datos {
            val j = JSONObject(texto)
            return Datos(
                lista(j.getJSONArray("cuentas")) { Cuenta(it.getString("id"), it.getString("nombre"), it.getString("proposito"), it.getLong("inicial"), it.getLong("minimo")) },
                lista(j.getJSONArray("movs")) {
                    Mov(it.getString("id"), it.getString("tipo"), it.getLong("monto"), it.getString("fecha"), it.getString("cuenta"),
                        it.optString("destino"), it.optString("quien"), it.optString("categoria", "Otros"), it.optString("nota"),
                        it.optString("foto"), it.optString("fijo"), it.optString("periodo"))
                },
                lista(j.getJSONArray("fijos")) { Fijo(it.getString("id"), it.getString("nombre"), it.getString("tipo"), it.getLong("monto"), it.getInt("dia"), it.getString("categoria"), it.getString("cuenta")) }
            )
        }
    }
}

class Almacen(context: Context) {
    private val archivo = File(context.filesDir, "datos.json")
    private val atomico = AtomicFile(archivo)
    val fotos = File(context.filesDir, "boletas").apply { mkdirs() }
    var datos by mutableStateOf(leer())
        private set

    private fun leer(): Datos {
        return try {
            Datos.deJson(String(atomico.readFully()))
        } catch (e: java.io.FileNotFoundException) {
            Datos()
        } catch (e: Exception) {
            archivo.copyTo(File(archivo.path + ".dañado"), overwrite = true)
            Datos()
        }
    }

    fun guardar(nuevo: Datos) {
        val salida = atomico.startWrite()
        try {
            salida.write(nuevo.aJson().toByteArray())
            atomico.finishWrite(salida)
            datos = nuevo
        } catch (e: Exception) {
            atomico.failWrite(salida)
            throw e
        }
    }

    fun guardarMov(m: Mov) = guardar(datos.copy(movs = datos.movs.filter { it.id != m.id } + m))
    fun borrarMov(m: Mov) {
        guardar(datos.copy(movs = datos.movs.filter { it.id != m.id }))
        if (m.foto.isNotEmpty()) File(fotos, m.foto).delete()
    }
}
