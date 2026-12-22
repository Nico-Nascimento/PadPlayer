package com.nico.padplayer.player

import com.nico.padplayer.player.EqRules.NameCheck
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** As ações do [Equalizer], sem gravar (sem `init`). */
class EqualizerTest {
    private val s get() = Equalizer.state.value

    @After
    fun reset() = Equalizer.resetForTest()

    @Test
    fun `mexer numa faixa nunca altera o preset`() {
        Equalizer.select("rock")
        Equalizer.setGain(0, 9)
        assertEquals("rock", s.presetId)
        assertTrue(s.modified)
        assertEquals(listOf(4, 3, 2, 0, -1, -1, 1, 2, 3, 3), EqRules.builtIn("rock")!!.gains)
        // Limitado a ±12; faixa inválida ignorada
        Equalizer.setGain(1, 40)
        assertEquals(12, s.gains[1])
        Equalizer.setGain(10, 3)
        assertEquals(10, s.gains.size)
    }

    @Test
    fun `desligado so prepara o ajuste`() {
        Equalizer.select("bass")
        assertTrue(Equalizer.curve === EqRules.FLAT)
        Equalizer.setEnabled(true)
        assertFalse(Equalizer.curve.isFlat)
        Equalizer.setEnabled(false)
        assertTrue(Equalizer.curve === EqRules.FLAT)
    }

    @Test
    fun `evitar distorcao comeca desligado e muda a curva`() {
        Equalizer.setEnabled(true)
        Equalizer.select("bass")
        assertFalse(s.protect)
        assertTrue(s.reductionDb < 0.0)
        assertEquals(0.0, Equalizer.curve.reductionDb, 0.0)
        Equalizer.setProtect(true)
        assertEquals(s.reductionDb, Equalizer.curve.reductionDb, 0.0)
        // Desligado, ligar a proteção só prepara
        Equalizer.setEnabled(false)
        assertTrue(Equalizer.curve === EqRules.FLAT)
        Equalizer.setEnabled(true)
        Equalizer.setProtect(false)
        assertEquals(0.0, Equalizer.curve.reductionDb, 0.0)
    }

    @Test
    fun `desfazer volta ao ajuste nao salvo`() {
        Equalizer.select("rock")
        Equalizer.setGain(2, 7)
        val before = s.gains
        Equalizer.select("pop")
        assertTrue(s.canUndo)
        // Ligar e desligar não mexem nele
        Equalizer.setEnabled(true)
        assertTrue(s.canUndo)
        Equalizer.undo()
        assertEquals(before, s.gains)
        assertEquals("rock", s.presetId)
        assertFalse(s.canUndo)

        // Com o ajuste salvo, trocar de preset não guarda nada
        Equalizer.select("pop")
        Equalizer.select("bass")
        assertFalse(s.canUndo)

        // Mexer numa faixa some com ele
        Equalizer.setGain(0, 1)
        Equalizer.select("pop")
        assertTrue(s.canUndo)
        Equalizer.setGain(0, 2)
        assertFalse(s.canUndo)
    }

    @Test
    fun `salvar, substituir, atualizar, renomear e excluir`() {
        Equalizer.setGain(4, 3)
        assertEquals(NameCheck.INVALID, Equalizer.saveAs("  ", false))
        assertEquals(NameCheck.RESERVED, Equalizer.saveAs("pop", false))
        assertEquals(NameCheck.OK, Equalizer.saveAs(" Igreja ", false))
        val id = s.presetId
        assertEquals("Igreja", s.preset!!.name)
        assertFalse(s.modified)

        // Mesmo nome: pede confirmação; confirmado, substitui com o mesmo id
        Equalizer.setGain(4, 5)
        assertEquals(NameCheck.EXISTS, Equalizer.saveAs("IGREJA", false))
        assertEquals(NameCheck.OK, Equalizer.saveAs("IGREJA", true))
        assertEquals(1, s.custom.size)
        assertEquals(id, s.presetId)
        assertEquals(5, s.custom[0].gains[4])

        // Atualizar grava no preset em uso
        Equalizer.setGain(4, 6)
        assertTrue(s.modified)
        Equalizer.update()
        assertFalse(s.modified)
        assertEquals(6, s.custom[0].gains[4])

        // Renomear: nome reservado ou de outro preset não vale; só as maiúsculas, sim
        Equalizer.saveAs("Ensaio", false)
        assertEquals(NameCheck.EXISTS, Equalizer.rename(id, "ensaio"))
        assertEquals(NameCheck.RESERVED, Equalizer.rename(id, "Rock"))
        assertEquals(NameCheck.OK, Equalizer.rename(id, "igreja"))
        assertEquals("igreja", s.custom.first { it.id == id }.name)

        // Excluir o que está em uso não muda o som
        val gains = s.gains
        val ensaio = s.presetId
        Equalizer.delete(ensaio)
        assertEquals("", s.presetId)
        assertEquals(gains, s.gains)
        assertTrue(s.unsaved)
        // Pronto não se exclui
        Equalizer.delete("rock")
        assertTrue(EqRules.builtIn("rock") != null)
    }
}
