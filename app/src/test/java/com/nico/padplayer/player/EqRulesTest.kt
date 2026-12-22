package com.nico.padplayer.player

import com.nico.padplayer.player.EqRules.NameCheck
import com.nico.padplayer.player.EqRules.Preset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EqRulesTest {

    @Test
    fun `presets prontos na ordem da spec, com 10 faixas dentro do limite`() {
        assertEquals(
            listOf("Normal", "Mais grave", "Mais agudo", "Grave e agudo", "Rock", "Pop", "Acústico", "Eletrônico"),
            EqRules.BUILT_IN.map { it.name },
        )
        EqRules.BUILT_IN.forEach { p ->
            assertEquals(10, p.gains.size)
            assertTrue(p.gains.all { it in EqRules.MIN_DB..EqRules.MAX_DB })
        }
        assertEquals(EqRules.FLAT_GAINS, EqRules.builtIn(EqRules.NORMAL_ID)!!.gains)
    }

    @Test
    fun `uma faixa sozinha reforca o seu centro`() {
        val gains = MutableList(10) { 0.0 }.also { it[1] = 6.0 }
        assertEquals(6.0, EqRules.responseDb(gains, 62.0, 48_000), 0.05)
        // Longe da faixa, quase nada
        assertEquals(0.0, EqRules.responseDb(gains, 4000.0, 48_000), 0.1)
    }

    @Test
    fun `reducao de volume`() {
        assertEquals(0.0, EqRules.reductionDb(EqRules.FLAT_GAINS), 0.0)
        // Só cortes: nada passa do limite, nada desce
        assertEquals(0.0, EqRules.reductionDb(List(10) { -6 }), 0.0)
        // Tudo em +12: cerca de 19 dB
        val all = EqRules.reductionDb(List(10) { 12 })
        assertTrue("tudo +12 desce $all", all in -21.0..-17.0)
        // Um reforço de 6 dB desce um pouco mais que 6
        val one = EqRules.reductionDb(MutableList(10) { 0 }.also { it[3] = 6 })
        assertEquals(-6.5, one, 0.1)
    }

    @Test
    fun `meio da passagem entre curvas sorteadas nao passa do limite`() {
        val rnd = Random(7)
        repeat(150) {
            val a = List(10) { rnd.nextInt(-12, 13) }
            val b = List(10) { rnd.nextInt(-12, 13) }
            val ra = EqRules.reductionDb(a)
            val rb = EqRules.reductionDb(b)
            for (t in listOf(0.25, 0.5, 0.75)) {
                val g = List(10) { a[it] + (b[it] - a[it]) * t }
                val level = EqRules.peakDb(g) + ra + (rb - ra) * t
                assertTrue("$a → $b em $t: $level dB", level <= 0.0)
            }
        }
    }

    @Test
    fun `curva plana e sempre a mesma referencia`() {
        assertTrue(EqRules.curve(EqRules.FLAT_GAINS, protect = true) === EqRules.FLAT)
        assertTrue(EqRules.curve(EqRules.FLAT_GAINS, protect = false) === EqRules.FLAT)
        assertTrue(EqRules.FLAT.isFlat)
        assertTrue(!EqRules.curve(EqRules.builtIn("bass")!!.gains, protect = true).isFlat)
        assertTrue(!EqRules.curve(EqRules.builtIn("bass")!!.gains, protect = false).isFlat)
    }

    @Test
    fun `evitar distorcao so desce o volume quando ligado`() {
        val bass = EqRules.builtIn("bass")!!.gains
        assertEquals(EqRules.reductionDb(bass), EqRules.curve(bass, protect = true).reductionDb, 0.0)
        assertTrue(EqRules.curve(bass, protect = true).reductionDb < 0.0)
        assertEquals(0.0, EqRules.curve(bass, protect = false).reductionDb, 0.0)
    }

    @Test
    fun `nomes`() {
        val mine = listOf(Preset("a", "Meu culto", EqRules.FLAT_GAINS))
        assertEquals(NameCheck.INVALID, EqRules.checkName("", mine))
        assertEquals(NameCheck.INVALID, EqRules.checkName("   ", mine))
        assertEquals(NameCheck.INVALID, EqRules.checkName("a".repeat(31), mine))
        assertEquals(NameCheck.OK, EqRules.checkName("  " + "a".repeat(30) + "  ", mine))
        // Conta caracteres, não unidades do Java: 30 emojis cabem
        assertEquals(NameCheck.OK, EqRules.checkName("🎸".repeat(30), mine))
        assertEquals(NameCheck.RESERVED, EqRules.checkName("rock", mine))
        assertEquals(NameCheck.RESERVED, EqRules.checkName(" Mais GRAVE ", mine))
        assertEquals(NameCheck.EXISTS, EqRules.checkName("MEU CULTO", mine))
        // Renomear: o próprio nome não conta, dá para mudar só as maiúsculas
        assertEquals(NameCheck.OK, EqRules.checkName("MEU CULTO", mine, selfId = "a"))
    }

    @Test
    fun `ganhos gravados`() {
        val g = listOf(1, -2, 3, 0, 12, -12, 0, 0, 5, 4)
        assertEquals(g, EqRules.parseGains(EqRules.formatGains(g)))
        assertNull(EqRules.parseGains("1,2,3,4,5,6,7,8,9"))
        assertNull(EqRules.parseGains("0,0,0,0,0,0,0,0,0,13"))
        assertNull(EqRules.parseGains("a,b"))
        assertNull(EqRules.parseGains(null))
    }

    @Test
    fun `presets seus vao e voltam`() {
        val list = listOf(
            Preset("x", "Igreja", listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)),
            Preset("y", "Ensaio", EqRules.FLAT_GAINS),
        )
        val parsed = EqRules.parsePresets(EqRules.presetsJson(list))
        assertEquals(list, parsed.presets)
        assertTrue(!parsed.damaged)
    }

    @Test
    fun `leitura com dados ruins`() {
        // Nada gravado: o padrão
        val empty = EqRules.load(emptyMap<String, Any>())
        assertEquals(false, empty.enabled)
        // Evitar distorção começa desligado (também para quem já usava o app antes da chave existir)
        assertEquals(false, empty.protect)
        assertEquals(true, EqRules.load(mapOf(EqRules.KEY_PROTECT to true)).protect)
        assertEquals(false, EqRules.load(mapOf(EqRules.KEY_PROTECT to "sim")).protect)
        assertEquals(EqRules.FLAT_GAINS, empty.gains)
        assertEquals(EqRules.NORMAL_ID, empty.presetId)
        assertNull(empty.backup)

        // JSON quebrado: lista vazia e o texto guardado
        val broken = EqRules.load(mapOf(EqRules.KEY_PRESETS to "[{oops"))
        assertEquals(emptyList<Preset>(), broken.custom)
        assertEquals("[{oops", broken.backup)

        // Segunda corrupção: a primeira cópia fica
        val second = EqRules.load(mapOf(EqRules.KEY_PRESETS to "[{oops", EqRules.KEY_DAMAGED to "antigo"))
        assertNull(second.backup)

        // Ganhos ruins com "ligado" bom
        val badGains = EqRules.load(mapOf(EqRules.KEY_ENABLED to true, EqRules.KEY_GAINS to "1,2"))
        assertEquals(true, badGains.enabled)
        assertEquals(EqRules.FLAT_GAINS, badGains.gains)

        // Um item com 9 valores é pulado, o outro fica
        val text = """[{"id":"a","name":"Bom","gains":[0,0,0,0,0,0,0,0,0,1]},""" +
            """{"id":"b","name":"Ruim","gains":[0,0,0,0,0,0,0,0,0]}]"""
        val partial = EqRules.load(mapOf(EqRules.KEY_PRESETS to text, EqRules.KEY_PRESET to "b"))
        assertEquals(listOf("a"), partial.custom.map { it.id })
        assertEquals(text, partial.backup)
        // O preset de origem não existe mais: ajuste sem nome
        assertEquals("", partial.presetId)

        // Tipo errado não derruba
        val wrong = EqRules.load(mapOf(EqRules.KEY_ENABLED to "sim", EqRules.KEY_PRESET to "rock"))
        assertEquals(false, wrong.enabled)
        assertEquals("rock", wrong.presetId)
    }
}
