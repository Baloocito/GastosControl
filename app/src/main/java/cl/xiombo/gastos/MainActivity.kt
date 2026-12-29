package cl.xiombo.gastos

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.pow

private val Tinta = Color(0xFF17130C)
private val Fondo = Color(0xFFFDF3D8)
private val Amarillo = Color(0xFFFFD23F)
private val Verde = Color(0xFF7EE08A)
private val Rojo = Color(0xFFFF8A7A)
private val Azul = Color(0xFF8FD3FF)
private val Morado = Color(0xFFC9B1FF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val almacen = Almacen(applicationContext)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Tinta, background = Fondo, surface = Fondo, secondaryContainer = Amarillo)) {
                App(almacen)
            }
        }
    }
}

private sealed interface Hoja {
    data class Movimiento(val mov: Mov?, val tipo: String = "gasto", val monto: Long = 0, val destino: String = "") : Hoja
    data class DeCuenta(val cuenta: Cuenta?) : Hoja
    data class DeFijo(val fijo: Fijo?) : Hoja
    data class Cuadrar(val cuenta: Cuenta) : Hoja
}

private fun aviso(c: android.content.Context, t: String) = Toast.makeText(c, t, Toast.LENGTH_LONG).show()

@Composable
private fun App(a: Almacen) {
    var pestana by rememberSaveable { mutableStateOf(0) }
    var hoja by remember { mutableStateOf<Hoja?>(null) }
    val cerrar = { hoja = null }
    BackHandler(hoja != null) { cerrar() }

    Scaffold(
        containerColor = Fondo,
        bottomBar = {
            if (hoja == null) NavigationBar(containerColor = Color.White) {
                listOf("🏠" to "Inicio", "🧾" to "Gastos", "🏦" to "Cuentas", "🐷" to "Plan").forEachIndexed { i, (icono, texto) ->
                    NavigationBarItem(selected = pestana == i, onClick = { pestana = i }, icon = { Text(icono) }, label = { Text(texto) })
                }
            }
        },
        floatingActionButton = {
            if (hoja == null && a.datos.cuentas.isNotEmpty())
                ExtendedFloatingActionButton(onClick = { hoja = Hoja.Movimiento(null) }, containerColor = Verde, contentColor = Tinta) { Text("+ Anotar") }
        }
    ) { margen ->
        key(hoja, pestana) {
            Column(
                Modifier.padding(margen).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (val h = hoja) {
                    is Hoja.Movimiento -> FormMov(a, h, cerrar)
                    is Hoja.DeCuenta -> FormCuenta(a, h.cuenta, cerrar)
                    is Hoja.DeFijo -> FormFijo(a, h.fijo, cerrar)
                    is Hoja.Cuadrar -> FormCuadrar(a, h.cuenta, cerrar)
                    null -> when {
                        a.datos.cuentas.isEmpty() -> {
                            Titulo("Gastos Control")
                            Caja(Amarillo) {
                                Text("Parte creando cada cuenta con lo que tienes hoy: CuentaRUT, efectivo, ahorro, tarjeta.")
                                Boton("+ Crear mi primera cuenta") { hoja = Hoja.DeCuenta(null) }
                            }
                            Respaldo(a)
                        }
                        pestana == 0 -> Inicio(a.datos)
                        pestana == 1 -> Movimientos(a) { hoja = it }
                        pestana == 2 -> Cuentas(a.datos) { hoja = it }
                        else -> Plan(a) { hoja = it }
                    }
                }
                Spacer(Modifier.height(72.dp))
            }
        }
    }
}

@Composable
private fun Caja(color: Color = Color.White, modifier: Modifier = Modifier.fillMaxWidth(), contenido: @Composable ColumnScope.() -> Unit) {
    val forma = RoundedCornerShape(14.dp)
    Box(modifier) {
        Box(Modifier.matchParentSize().offset(4.dp, 4.dp).background(Tinta, forma))
        Column(
            Modifier.fillMaxWidth().background(color, forma).border(3.dp, Tinta, forma).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = contenido
        )
    }
}

@Composable
private fun Boton(texto: String, color: Color = Color.White, modifier: Modifier = Modifier, activo: Boolean = true, alTocar: () -> Unit) {
    Button(
        onClick = alTocar, modifier = modifier, enabled = activo, shape = RoundedCornerShape(10.dp), border = BorderStroke(3.dp, Tinta),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Tinta)
    ) { Text(texto, fontWeight = FontWeight.Bold) }
}

@Composable
private fun Titulo(t: String) = Text(t, fontSize = 24.sp, fontWeight = FontWeight.Black)

@Composable
private fun Fila(izquierda: String, derecha: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(izquierda, Modifier.weight(1f))
    Text(derecha, fontWeight = FontWeight.Bold)
}

@Composable
private fun Campo(etiqueta: String, valor: String, teclado: KeyboardType = KeyboardType.Text, cambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor, onValueChange = cambiar, label = { Text(etiqueta) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = teclado), modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun Elegir(etiqueta: String, opciones: List<Pair<String, String>>, elegido: String, cambiar: (String) -> Unit) {
    Column {
        Text(etiqueta, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            opciones.forEach { (valor, texto) -> Boton(texto, if (valor == elegido) Amarillo else Color.White) { cambiar(valor) } }
        }
    }
}

@Composable
private fun Borrar(accion: () -> Unit) {
    var seguro by remember { mutableStateOf(false) }
    Boton(if (seguro) "Toca otra vez para borrar" else "Borrar", if (seguro) Rojo else Color.White, Modifier.fillMaxWidth()) {
        if (seguro) accion() else seguro = true
    }
}

@Composable
private fun Cabecera(t: String, cerrar: () -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Titulo(t)
    Boton("✕") { cerrar() }
}

@Composable
private fun Inicio(d: Datos) {
    val mes = YearMonth.now()
    val gastos = d.gastado(mes)
    val entro = d.delMes(mes).filter { it.tipo == "ingreso" }.sumOf { it.monto }
    val salio = gastos.values.sum()
    Titulo("Gastos Control")
    Caja(Amarillo) {
        Text("Libre para gastar (ya sin los fijos pendientes)")
        Text(clp(d.libre()), fontSize = 34.sp, fontWeight = FontWeight.Black)
        Text("En cuentas de gasto: ${clp(d.suma("gastos"))}")
    }
    Caja(Verde) { Fila("Ahorrado", clp(d.suma("ahorro"))) }
    Caja(Azul) { Fila("Colocado", clp(d.suma("inversion"))) }
    Caja(Rojo) { Fila("Deuda", clp(maxOf(0L, -d.suma("credito")))) }
    Caja(Morado) { Fila("Gasto invisible este mes", clp(gastos["Gasto invisible"] ?: 0L)) }
    d.alertas().forEach { Caja(Rojo) { Text("⚠️ $it") } }
    Caja {
        Fila("Entró este mes", clp(entro))
        Fila("Salió", clp(salio))
        Fila("Quedó", clp(entro - salio))
    }
    Titulo("En qué se fue")
    Caja {
        if (gastos.isEmpty()) Text("Sin gastos este mes.")
        val tope = gastos.values.maxOrNull() ?: 1L
        gastos.entries.sortedByDescending { it.value }.forEach { (cat, v) ->
            Fila(cat, clp(v))
            Box(Modifier.fillMaxWidth().height(12.dp).border(2.dp, Tinta)) {
                Box(Modifier.fillMaxWidth(v.toFloat() / tope).fillMaxHeight().background(Amarillo))
            }
        }
    }
}

@Composable
private fun Movimientos(a: Almacen, abrir: (Hoja) -> Unit) {
    val d = a.datos
    var mes by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var buscar by rememberSaveable { mutableStateOf("") }
    val actual = YearMonth.parse(mes)
    Titulo("Movimientos")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Boton("◀") { mes = actual.minusMonths(1).toString() }
        Text("${actual.monthValue}/${actual.year}", fontWeight = FontWeight.Bold)
        Boton("▶") { mes = actual.plusMonths(1).toString() }
    }
    Campo("Buscar persona, comercio o categoría", buscar) { buscar = it }
    val lista = d.delMes(actual)
        .filter { "${it.quien} ${it.categoria} ${it.nota}".contains(buscar, ignoreCase = true) }
        .sortedByDescending { it.fecha }
    if (lista.isEmpty()) Text("Nada por aquí.")
    lista.forEach { m ->
        Caja(modifier = Modifier.fillMaxWidth().clickable { abrir(Hoja.Movimiento(m, m.tipo)) }) {
            val titulo = when (m.tipo) {
                "mover" -> "${d.nombre(m.cuenta)} → ${d.nombre(m.destino)}"
                "ajuste" -> "Cuadre de ${d.nombre(m.cuenta)}"
                else -> m.quien.ifBlank { m.categoria }
            }
            val monto = when (m.tipo) {
                "gasto" -> clp(-m.monto)
                "mover" -> "⇄ " + clp(m.monto)
                else -> clp(m.monto)
            }
            Fila(titulo, monto)
            Text("${m.fecha} · ${m.categoria}" + if (m.foto.isNotEmpty()) " · 📎 boleta" else "", fontSize = 13.sp)
        }
    }
    Respaldo(a)
}

@Composable
private fun Respaldo(a: Almacen) {
    val c = LocalContext.current
    var porRestaurar by remember { mutableStateOf<Datos?>(null) }
    fun escribir(uri: Uri?, texto: String) {
        if (uri == null) return
        runCatching { c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(texto.toByteArray()) } }
            .onSuccess { aviso(c, "Archivo guardado") }.onFailure { aviso(c, "No se pudo guardar") }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { escribir(it, a.datos.csv()) }
    val copia = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { escribir(it, a.datos.aJson()) }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { Datos.deJson(c.contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }) }
            .onSuccess { porRestaurar = it }.onFailure { aviso(c, "Ese archivo no es un respaldo válido") }
    }
    Boton("Exportar a Excel (CSV)") { csv.launch("gastos.csv") }
    Boton("Guardar respaldo (sin fotos)") { copia.launch("gastos-respaldo.json") }
    Boton("Restaurar respaldo") { abrir.launch(arrayOf("*/*")) }
    porRestaurar?.let { nuevo ->
        AlertDialog(
            onDismissRequest = { porRestaurar = null },
            title = { Text("¿Reemplazar tus datos?") },
            text = { Text("El respaldo trae ${nuevo.movs.size} movimientos y reemplaza lo que hay ahora.") },
            confirmButton = { TextButton(onClick = { a.guardar(nuevo); porRestaurar = null }) { Text("Reemplazar") } },
            dismissButton = { TextButton(onClick = { porRestaurar = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun Cuentas(d: Datos, abrir: (Hoja) -> Unit) {
    Titulo("Cuentas")
    d.cuentas.forEach { cuenta ->
        val color = when (cuenta.proposito) { "gastos" -> Amarillo; "ahorro" -> Verde; "inversion" -> Azul; else -> Rojo }
        Caja(color) {
            Fila(cuenta.nombre, clp(d.saldo(cuenta)))
            Text(PROPOSITOS.firstOrNull { it.first == cuenta.proposito }?.second ?: "", fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Boton("Cuadrar saldo") { abrir(Hoja.Cuadrar(cuenta)) }
                Boton("Editar") { abrir(Hoja.DeCuenta(cuenta)) }
            }
        }
    }
    Boton("+ Cuenta") { abrir(Hoja.DeCuenta(null)) }
    if (d.cuentas.size > 1) Boton("⇄ Mover lucas") { abrir(Hoja.Movimiento(null, "mover")) }
}

@Composable
private fun Plan(a: Almacen, abrir: (Hoja) -> Unit) {
    val d = a.datos
    val c = LocalContext.current
    var ahorrar by rememberSaveable { mutableStateOf(20) }
    var colocar by rememberSaveable { mutableStateOf(10) }
    val base = maxOf(0L, d.libre())
    val paraAhorro = base * ahorrar / 100
    val paraColocar = base * colocar / 100

    fun mover(proposito: String, monto: Long) {
        val hacia = d.cuentas.firstOrNull { it.proposito == proposito }
        if (hacia == null) aviso(c, "Primero crea una cuenta de ese tipo")
        else if (monto <= 0) aviso(c, "No hay monto para mover")
        else abrir(Hoja.Movimiento(null, "mover", monto, hacia.id))
    }

    Titulo("Plan")
    Caja {
        Text("Sobre ${clp(base)} libres", fontWeight = FontWeight.Bold)
        Text("Ahorrar $ahorrar% = ${clp(paraAhorro)}")
        Slider(value = ahorrar.toFloat(), valueRange = 0f..100f, onValueChange = { ahorrar = it.toInt(); colocar = minOf(colocar, 100 - ahorrar) })
        Text("Colocar $colocar% = ${clp(paraColocar)}")
        Slider(value = colocar.toFloat(), valueRange = 0f..100f, onValueChange = { colocar = it.toInt(); ahorrar = minOf(ahorrar, 100 - colocar) })
        Fila("Te quedan para vivir", clp(base - paraAhorro - paraColocar))
        Boton("Mover al ahorro", Verde) { mover("ahorro", paraAhorro) }
        Boton("Mover a colocación", Azul) { mover("inversion", paraColocar) }
        Text("Solo lo anota; la transferencia real la haces en tu banco.", fontSize = 13.sp)
    }

    var monto by rememberSaveable { mutableStateOf("100000") }
    var tasa by rememberSaveable { mutableStateOf("0.4") }
    var meses by rememberSaveable { mutableStateOf("12") }
    Caja(Azul) {
        Text("Simulador de colocación", fontWeight = FontWeight.Bold)
        Campo("Monto", monto, KeyboardType.Number) { monto = it }
        Campo("Tasa mensual % (la de tu banco)", tasa, KeyboardType.Decimal) { tasa = it }
        Campo("Meses", meses, KeyboardType.Number) { meses = it }
        val inicial = numero(monto)
        val final = (inicial * (1 + (tasa.replace(',', '.').toDoubleOrNull() ?: 0.0) / 100).pow(numero(meses).coerceIn(0, 600).toInt())).toLong()
        Fila("Al final", clp(final))
        Fila("Ganas", clp(final - inicial))
    }

    Titulo("Fijos de cada mes")
    val mes = YearMonth.now()
    d.fijos.sortedBy { it.dia }.forEach { f ->
        Caja {
            Fila("${f.nombre} (día ${f.dia})", clp(if (f.tipo == "gasto") -f.monto else f.monto))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.pagado(f, mes)) Text("✅ Anotado este mes")
                else Boton("Registrar", Verde) {
                    if (d.cuentas.none { it.id == f.cuenta }) aviso(c, "Edita el fijo y elige una cuenta")
                    else a.guardarMov(Mov(nuevoId(), f.tipo, f.monto, LocalDate.now().toString(), f.cuenta,
                        quien = f.nombre, categoria = f.categoria, fijo = f.id, periodo = mes.toString()))
                }
                Boton("Editar") { abrir(Hoja.DeFijo(f)) }
            }
        }
    }
    Boton("+ Fijo") { abrir(Hoja.DeFijo(null)) }
}

@Composable
private fun FormMov(a: Almacen, h: Hoja.Movimiento, cerrar: () -> Unit) {
    val c = LocalContext.current
    val d = a.datos
    val viejo = h.mov
    val principal = (d.cuentas.firstOrNull { it.proposito == "gastos" } ?: d.cuentas.first()).id
    var tipo by remember { mutableStateOf(h.tipo) }
    var monto by remember { mutableStateOf((viejo?.monto ?: h.monto).let { if (it == 0L) "" else it.toString() }) }
    var cuenta by remember { mutableStateOf(viejo?.cuenta ?: principal) }
    var destino by remember { mutableStateOf(viejo?.destino?.ifEmpty { null } ?: h.destino) }
    var quien by remember { mutableStateOf(viejo?.quien ?: "") }
    var categoria by remember { mutableStateOf(viejo?.categoria ?: "Comida") }
    var fecha by remember { mutableStateOf(viejo?.fecha ?: LocalDate.now().toString()) }
    var nota by remember { mutableStateOf(viejo?.nota ?: "") }
    var foto by remember { mutableStateOf(viejo?.foto ?: "") }
    var estado by remember { mutableStateOf("Toma o elige la foto y te propongo los montos.") }
    var propuestos by remember { mutableStateOf(emptyList<Long>()) }

    // Las fotos nuevas que no quedan guardadas se borran al cerrar.
    val nuevas = remember { mutableListOf<String>() }
    DisposableEffect(Unit) {
        onDispose {
            nuevas.filter { n -> a.datos.movs.none { it.foto == n } }.forEach { File(a.fotos, it).delete() }
        }
    }

    fun usar(uri: Uri) {
        runCatching { guardarFoto(c, uri, a.fotos) }
            .onFailure { aviso(c, "No pude abrir esa imagen") }
            .onSuccess { archivo ->
                nuevas += archivo.name
                foto = archivo.name
                estado = "Leyendo…"
                leerBoleta(archivo) { r ->
                    if (r == null) estado = "No pude leerla. Escribe el monto."
                    else {
                        propuestos = r.montos
                        if (monto.isEmpty()) r.montos.firstOrNull()?.let { monto = it.toString() }
                        if (quien.isEmpty()) quien = r.comercio
                        if (r.fecha.isNotEmpty() && viejo == null) fecha = r.fecha
                        estado = if (r.montos.isEmpty()) "No encontré montos. Escríbelo tú." else "Revisa el monto antes de guardar:"
                    }
                }
            }
    }

    val temporal = remember { File(c.cacheDir, "camara.jpg") }
    val uriTemporal = remember { FileProvider.getUriForFile(c, "cl.xiombo.gastos.files", temporal) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) usar(uriTemporal) }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) usar(uri) }

    Cabecera(if (viejo == null) "Anotar" else "Editar", cerrar)

    if (tipo == "ajuste" && viejo != null) {
        Caja(Morado) { Text("Diferencia en ${d.nombre(viejo.cuenta)} el ${viejo.fecha}: ${clp(viejo.monto)}") }
        Campo("Si sabes en qué fue, anótalo", nota) { nota = it }
        Boton("Guardar", Verde, Modifier.fillMaxWidth()) { a.guardarMov(viejo.copy(nota = nota)); cerrar() }
        Borrar { a.borrarMov(viejo); cerrar() }
        return
    }

    if (viejo == null) Elegir("Tipo", listOf("gasto" to "Gasto", "ingreso" to "Ingreso", "mover" to "Mover"), tipo) { tipo = it }

    if (tipo != "mover") Caja(Azul) {
        Text("Boleta o comprobante", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Boton("📷 Cámara") {
                runCatching { camara.launch(uriTemporal) }.onFailure { aviso(c, "No encontré una app de cámara") }
            }
            Boton("🖼 Galería") { galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        Text(estado, fontSize = 13.sp)
        if (propuestos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            propuestos.forEach { p -> Boton(clp(p), if (numero(monto) == p) Amarillo else Color.White) { monto = p.toString() } }
        }
        if (foto.isNotEmpty()) {
            val imagen = remember(foto) {
                BitmapFactory.decodeFile(File(a.fotos, foto).path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
            }
            if (imagen != null) Image(imagen, "Boleta", Modifier.fillMaxWidth().heightIn(max = 360.dp))
        }
    }

    Campo("Monto ($)", monto, KeyboardType.Number) { monto = it }
    val opciones = d.cuentas.map { it.id to "${it.nombre} (${clp(d.saldo(it))})" }
    if (tipo == "mover") {
        Elegir("Desde", opciones, cuenta) { cuenta = it }
        Elegir("Hacia", opciones, destino) { destino = it }
    } else {
        Campo(if (tipo == "gasto") "¿A quién le pagaste o depositaste?" else "¿Quién te pagó?", quien) { quien = it }
        Elegir("Categoría", CATEGORIAS.dropLast(1).map { it to it }, categoria) { categoria = it }
        Elegir("Cuenta", opciones, cuenta) { cuenta = it }
    }
    Campo("Fecha (año-mes-día)", fecha) { fecha = it }
    Campo("Nota", nota) { nota = it }

    Boton("Guardar", Verde, Modifier.fillMaxWidth(), activo = estado != "Leyendo…") {
        val valor = numero(monto)
        val dia = runCatching { LocalDate.parse(fecha.trim()).toString() }.getOrNull()
        when {
            valor <= 0 -> aviso(c, "Pon un monto mayor que cero")
            dia == null -> aviso(c, "La fecha va como 2026-12-31")
            tipo == "mover" && (destino.isEmpty() || destino == cuenta) -> aviso(c, "Elige dos cuentas distintas")
            else -> {
                val mover = tipo == "mover"
                a.guardarMov(Mov(viejo?.id ?: nuevoId(), tipo, valor, dia, cuenta,
                    destino = if (mover) destino else "", quien = if (mover) "" else quien.trim(),
                    categoria = if (mover) "Movimiento" else categoria, nota = nota.trim(), foto = if (mover) "" else foto,
                    fijo = viejo?.fijo ?: "", periodo = viejo?.periodo ?: ""))
                if (viejo != null && viejo.foto.isNotEmpty() && viejo.foto != foto) File(a.fotos, viejo.foto).delete()
                cerrar()
            }
        }
    }
    if (viejo != null) Borrar { a.borrarMov(viejo); cerrar() }
}

@Composable
private fun FormCuenta(a: Almacen, vieja: Cuenta?, cerrar: () -> Unit) {
    val c = LocalContext.current
    var nombre by remember { mutableStateOf(vieja?.nombre ?: "") }
    var proposito by remember { mutableStateOf(vieja?.proposito ?: "gastos") }
    var inicial by remember { mutableStateOf(vieja?.inicial?.toString() ?: "") }
    var minimo by remember { mutableStateOf(vieja?.minimo?.takeIf { it > 0 }?.toString() ?: "") }
    Cabecera(if (vieja == null) "Nueva cuenta" else "Editar cuenta", cerrar)
    Campo("Nombre", nombre) { nombre = it }
    Elegir("Para qué es", PROPOSITOS, proposito) { proposito = it }
    Campo("Saldo inicial (deuda con signo menos)", inicial) { inicial = it }
    Campo("Avisarme si baja de", minimo, KeyboardType.Number) { minimo = it }
    Boton("Guardar", Verde, Modifier.fillMaxWidth()) {
        if (nombre.isBlank()) aviso(c, "Ponle un nombre")
        else {
            val nueva = Cuenta(vieja?.id ?: nuevoId(), nombre.trim(), proposito, numero(inicial), maxOf(0L, numero(minimo)))
            val lista = a.datos.cuentas
            a.guardar(a.datos.copy(cuentas = if (vieja == null) lista + nueva else lista.map { if (it.id == nueva.id) nueva else it }))
            cerrar()
        }
    }
    if (vieja != null) Borrar {
        val enUso = a.datos.movs.any { it.cuenta == vieja.id || it.destino == vieja.id } || a.datos.fijos.any { it.cuenta == vieja.id }
        if (enUso) aviso(c, "Tiene movimientos o fijos; bórralos o cámbialos primero")
        else { a.guardar(a.datos.copy(cuentas = a.datos.cuentas.filter { it.id != vieja.id })); cerrar() }
    }
}

@Composable
private fun FormFijo(a: Almacen, viejo: Fijo?, cerrar: () -> Unit) {
    val c = LocalContext.current
    var nombre by remember { mutableStateOf(viejo?.nombre ?: "") }
    var tipo by remember { mutableStateOf(viejo?.tipo ?: "gasto") }
    var monto by remember { mutableStateOf(viejo?.monto?.toString() ?: "") }
    var dia by remember { mutableStateOf(viejo?.dia?.toString() ?: "1") }
    var categoria by remember { mutableStateOf(viejo?.categoria ?: "Servicios") }
    var cuenta by remember { mutableStateOf(viejo?.cuenta ?: a.datos.cuentas.first().id) }
    Cabecera(if (viejo == null) "Nuevo fijo" else "Editar fijo", cerrar)
    Elegir("Tipo", listOf("gasto" to "Gasto", "ingreso" to "Ingreso"), tipo) { tipo = it }
    Campo("Nombre (arriendo, sueldo, internet…)", nombre) { nombre = it }
    Campo("Monto ($)", monto, KeyboardType.Number) { monto = it }
    Campo("Día del mes", dia, KeyboardType.Number) { dia = it }
    Elegir("Categoría", CATEGORIAS.dropLast(1).map { it to it }, categoria) { categoria = it }
    Elegir("Cuenta", a.datos.cuentas.map { it.id to it.nombre }, cuenta) { cuenta = it }
    Boton("Guardar", Verde, Modifier.fillMaxWidth()) {
        if (nombre.isBlank() || numero(monto) <= 0) aviso(c, "Falta el nombre o el monto")
        else {
            val f = Fijo(viejo?.id ?: nuevoId(), nombre.trim(), tipo, numero(monto), numero(dia).coerceIn(1, 31).toInt(), categoria, cuenta)
            a.guardar(a.datos.copy(fijos = a.datos.fijos.filter { it.id != f.id } + f))
            cerrar()
        }
    }
    if (viejo != null) Borrar { a.guardar(a.datos.copy(fijos = a.datos.fijos.filter { it.id != viejo.id })); cerrar() }
}

@Composable
private fun FormCuadrar(a: Almacen, cuenta: Cuenta, cerrar: () -> Unit) {
    val c = LocalContext.current
    var real by remember { mutableStateOf("") }
    val saldo = a.datos.saldo(cuenta)
    Cabecera("Cuadrar ${cuenta.nombre}", cerrar)
    Caja { Text("La app dice ${clp(saldo)}. Escribe lo que hay de verdad; la diferencia queda como gasto invisible.") }
    Campo("Saldo real ($)", real) { real = it }
    Boton("Guardar", Verde, Modifier.fillMaxWidth()) {
        if (real.none { it.isDigit() }) aviso(c, "Escribe el saldo real")
        else {
            val dif = numero(real) - saldo
            if (dif != 0L) a.guardarMov(Mov(nuevoId(), "ajuste", dif, LocalDate.now().toString(), cuenta.id,
                categoria = if (dif < 0) "Gasto invisible" else "Otros"))
            cerrar()
        }
    }
}
