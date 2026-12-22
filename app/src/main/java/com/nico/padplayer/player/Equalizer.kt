package com.nico.padplayer.player

import android.content.Context
import android.content.SharedPreferences
import com.nico.padplayer.player.EqRules.NameCheck
import com.nico.padplayer.player.EqRules.Preset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** O ajuste do equalizador como a aba o mostra. */
data class EqState(
    val enabled: Boolean = false,
    val gains: List<Int> = EqRules.FLAT_GAINS,
    /** *Evitar distorção*: o volume geral desce pelo [reductionDb]. Começa desligado. */
    val protect: Boolean = false,
    /** Quanto o volume desce com [protect] ligado (0 ou negativo). */
    val reductionDb: Double = 0.0,
    /** Preset de origem; "" = ajuste sem nome. */
    val presetId: String = EqRules.NORMAL_ID,
    /** Presets seus, do mais antigo ao mais novo. */
    val custom: List<Preset> = emptyList(),
    val canUndo: Boolean = false,
) {
    val preset: Preset? get() = EqRules.builtIn(presetId) ?: custom.firstOrNull { it.id == presetId }
    val isCustom: Boolean get() = custom.any { it.id == presetId }

    /** O preset de origem existe, mas os ganhos não são mais os dele. */
    val modified: Boolean get() = preset?.let { it.gains != gains } ?: false

    /** "Alterado" ou "Ajuste sem nome": trocar de preset guarda este ajuste para o *Desfazer*. */
    val unsaved: Boolean get() = preset == null || modified

    /** Ligado e com algum ganho: é o que a exportação pode incluir. */
    val audible: Boolean get() = enabled && gains.any { it != 0 }
}

/**
 * Equalizador do app todo: um ajuste só, guardado em `eq_settings`, mais os presets seus.
 * Chamado na thread principal; os decks leem [curve] na thread de áudio.
 */
object Equalizer {
    private var prefs: SharedPreferences? = null

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    /** Alvo dos filtros dos dois decks: plana se desligado. Trocada inteira a cada mudança. */
    @Volatile
    var curve: EqRules.Curve = EqRules.FLAT
        private set

    /** Ajuste anterior a uma troca de preset (ganhos, preset), só na memória. */
    private var undo: Pair<List<Int>, String>? = null

    /** Depois de [Click.init] e antes de [PlayerEngine.init]. */
    fun init(context: Context) {
        val p = context.getSharedPreferences("eq_settings", Context.MODE_PRIVATE)
        prefs = p
        val loaded = runCatching { EqRules.load(p.all) }.getOrElse { EqRules.load(emptyMap<String, Any>()) }
        // A cópia do texto original vem antes de qualquer gravação
        loaded.backup?.let { p.edit().putString(EqRules.KEY_DAMAGED, it).commit() }
        publish(
            EqState(
                enabled = loaded.enabled,
                protect = loaded.protect,
                gains = loaded.gains,
                presetId = loaded.presetId,
                custom = loaded.custom,
            )
        )
    }

    fun setEnabled(on: Boolean) {
        if (_state.value.enabled == on) return
        publish(_state.value.copy(enabled = on))
        prefs?.edit()?.putBoolean(EqRules.KEY_ENABLED, on)?.apply()
    }

    fun setProtect(on: Boolean) {
        if (_state.value.protect == on) return
        publish(_state.value.copy(protect = on))
        prefs?.edit()?.putBoolean(EqRules.KEY_PROTECT, on)?.apply()
    }

    fun setGain(band: Int, db: Int) {
        if (band !in 0 until EqRules.BANDS) return
        val s = _state.value
        val gains = s.gains.toMutableList().also { it[band] = EqRules.clampGain(db) }
        undo = null
        if (gains == s.gains && !s.canUndo) return
        publish(s.copy(gains = gains))
        saveCurrent()
    }

    fun select(id: String) {
        val s = _state.value
        val p = EqRules.builtIn(id) ?: s.custom.firstOrNull { it.id == id } ?: return
        undo = if (s.unsaved) s.gains to s.presetId else null
        publish(s.copy(gains = p.gains, presetId = p.id))
        saveCurrent()
    }

    fun undo() {
        val (gains, presetId) = undo ?: return
        undo = null
        val s = _state.value
        // O preset de origem pode ter sido excluído depois: o ajuste volta sem nome
        val id = presetId.takeIf { EqRules.builtIn(it) != null || s.custom.any { c -> c.id == it } } ?: ""
        publish(s.copy(gains = gains, presetId = id))
        saveCurrent()
    }

    /** Cria um preset seu com o ajuste atual; [replace] substitui o de mesmo nome. */
    fun saveAs(name: String, replace: Boolean): NameCheck {
        val s = _state.value
        val check = EqRules.checkName(name, s.custom)
        if (check == NameCheck.INVALID || check == NameCheck.RESERVED) return check
        if (check == NameCheck.EXISTS && !replace) return check
        val clean = EqRules.cleanName(name)
        val existing = s.custom.firstOrNull { it.name.equals(clean, ignoreCase = true) }
        val custom = if (existing != null) {
            s.custom.map { if (it.id == existing.id) Preset(it.id, clean, s.gains) else it }
        } else {
            s.custom + Preset(UUID.randomUUID().toString(), clean, s.gains)
        }
        val id = existing?.id ?: custom.last().id
        undo = null
        publish(s.copy(custom = custom, presetId = id))
        savePresets()
        saveCurrent()
        return NameCheck.OK
    }

    /** Grava o ajuste atual no preset seu em uso. */
    fun update() {
        val s = _state.value
        if (!s.isCustom) return
        undo = null
        publish(s.copy(custom = s.custom.map { if (it.id == s.presetId) it.copy(gains = s.gains) else it }))
        savePresets()
    }

    fun rename(id: String, name: String): NameCheck {
        val s = _state.value
        if (s.custom.none { it.id == id }) return NameCheck.INVALID
        val check = EqRules.checkName(name, s.custom, selfId = id)
        if (check != NameCheck.OK) return check
        val clean = EqRules.cleanName(name)
        publish(s.copy(custom = s.custom.map { if (it.id == id) it.copy(name = clean) else it }))
        savePresets()
        return NameCheck.OK
    }

    /** Exclui um preset seu; se estava em uso, o som não muda: fica como ajuste sem nome. */
    fun delete(id: String) {
        val s = _state.value
        if (s.custom.none { it.id == id }) return
        undo = null
        publish(
            s.copy(
                custom = s.custom.filter { it.id != id },
                presetId = if (s.presetId == id) "" else s.presetId,
            )
        )
        savePresets()
        saveCurrent()
    }

    /** Põe o estado e a curva dos decks; o [EqState.canUndo] segue o [undo]. */
    private fun publish(s: EqState) {
        val reduction = EqRules.reductionDb(s.gains)
        val next = s.copy(reductionDb = reduction, canUndo = undo != null)
        val old = _state.value
        _state.value = next
        // Só uma mudança no som troca a referência: os decks recomeçam a passagem a cada troca
        if (next.enabled != old.enabled || next.gains != old.gains || next.protect != old.protect) {
            curve = if (!next.enabled || next.gains.all { it == 0 }) EqRules.FLAT
            else EqRules.Curve(next.gains, if (next.protect) reduction else 0.0)
        }
    }

    private fun saveCurrent() {
        val s = _state.value
        prefs?.edit()
            ?.putString(EqRules.KEY_GAINS, EqRules.formatGains(s.gains))
            ?.putString(EqRules.KEY_PRESET, s.presetId)
            ?.apply()
    }

    private fun savePresets() {
        prefs?.edit()?.putString(EqRules.KEY_PRESETS, EqRules.presetsJson(_state.value.custom))?.apply()
    }

    /** Volta ao padrão, sem gravar (testes). */
    internal fun resetForTest() {
        prefs = null
        undo = null
        _state.value = EqState()
        curve = EqRules.FLAT
    }
}
