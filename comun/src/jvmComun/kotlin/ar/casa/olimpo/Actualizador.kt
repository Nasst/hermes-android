package ar.casa.olimpo

sealed interface Novedad {
    data object Nada : Novedad
    data object Buscando : Novedad
    data object AlDia : Novedad
    data class Bajando(val version: String) : Novedad
    data class Lista(val version: String) : Novedad
    data class Fallo(val motivo: String) : Novedad
}

/** Para sistemas donde la app se actualiza sola. En Android lo hace F-Droid. */
interface Actualizador {
    /** Estado de Compose: al cambiar se redibuja. */
    val novedad: Novedad
    suspend fun buscar()
    /** Cierra la app y la vuelve a abrir en la versión nueva. */
    fun aplicar()
}

/** «1.10.2» → [1, 10, 2]; nulo si no son tres números. */
fun partesVersion(v: String): List<Int>? = v.split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.size == 3 }

fun esMasNueva(v: String, que: String): Boolean {
    val a = partesVersion(v) ?: return false
    val b = partesVersion(que) ?: return false
    for (i in 0..2) if (a[i] != b[i]) return a[i] > b[i]
    return false
}
