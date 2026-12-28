package fr.atelier.proof
object KotlinProof {
    @JvmStatic fun check(values: IntArray): Int = values.filter { it > 0 }.sum() + 17
}
