package com.nico.padplayer.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.core.app.ShareCompat
import com.nico.padplayer.data.Track

/**
 * Abre a tela do Android com os apps que recebem áudio (WhatsApp, Drive, Bluetooth…) e entrega os
 * arquivos originais. [missing] diz quais músicas não estão mais no celular: elas ficam de fora.
 */
fun shareTracks(context: Context, tracks: List<Track>, missing: (Track) -> Boolean = { false }) {
    // A mesma música pode estar repetida na lista
    val (gone, found) = tracks.distinctBy { it.id }.partition(missing)
    if (found.isEmpty()) {
        if (gone.isNotEmpty()) toast(context, "Arquivo não encontrado no celular")
        return
    }
    try {
        // O ShareCompat também dá ao app escolhido a permissão de ler só estes arquivos
        ShareCompat.IntentBuilder(context)
            .setType("audio/*")
            .setChooserTitle(if (found.size == 1) "Compartilhar música" else "Compartilhar ${found.size} músicas")
            .apply { found.forEach { addStream(Uri.parse(it.uri)) } }
            .startChooser()
        if (gone.isNotEmpty()) toast(context, "${gone.size} fora do envio: arquivo não encontrado no celular")
    } catch (e: Exception) {
        // Arquivo apagado agora há pouco ou músicas demais de uma vez: não pode derrubar o app tocando
        Log.w("Share", "Falha ao compartilhar ${found.size} música(s)", e)
        toast(
            context,
            if (found.size == 1) "Não foi possível compartilhar a música"
            else "Não foi possível compartilhar. Tente com menos músicas",
        )
    }
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
