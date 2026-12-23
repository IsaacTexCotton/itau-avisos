package app.itauavisos

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build

/** O que uma tela aberta põe em dia. Gastos (a primeira tela) e Verificações fazem o mesmo. */
internal object Partida {
    /** Em toda volta à tela: com ela aberta o Android sempre deixa ligar o ícone fixo. */
    fun aoMostrar(tela: Activity) {
        Envio.garantirSinalDeVida(tela)
        VigiaLeitura.agendar(tela)
        IconeFixo.garantir(tela)
        Livro.acompanharNaTela(tela)
        WidgetTela.atualizar(tela)
    }

    /**
     * No Android 13 em diante, o ícone só aparece na barra com a permissão de notificações. Pede só ao abrir o app e no botão do ícone:
     * pedir em onResume repetia o pedido logo depois de um "não", porque a janela de permissão pausa a tela e a devolve.
     */
    fun pedirPermissaoDoIcone(tela: Activity) {
        if (Build.VERSION.SDK_INT >= 33 && IconeFixo.ligado(tela) &&
            tela.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            tela.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }
}
