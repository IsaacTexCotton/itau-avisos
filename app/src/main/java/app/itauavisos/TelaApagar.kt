package app.itauavisos

import android.app.AlertDialog
import android.os.Bundle
import android.widget.CheckBox
import android.widget.Toast
import app.itauavisos.core.LivroCategorias
import app.itauavisos.core.ResumoApagar
import java.io.IOException

/**
 * Apagar o histórico: só o que veio do extrato, ou tudo. Mostra quantos gastos saem, pede uma confirmação e volta para a lista, onde o
 * Desfazer fica por [LivroCategorias.DIAS_PARA_DESFAZER] dias (plano revisado em 23/12/2026).
 */
class TelaApagar : TelaDeTextos() {
    private var esquecerLugares = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        esquecerLugares = savedInstanceState?.getBoolean(ESQUECER) ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(ESQUECER, esquecerLugares)
    }

    override fun onResume() {
        super.onResume()
        Livro.acompanharNaTela(this)
        desenhar()
    }

    private fun desenhar(): Unit = refazer {
        val agora = TelaGastos.agora()
        val lugares = Livro.ler(this).lugares.size
        texto("Você confirma antes, e depois ainda pode desfazer por ${LivroCategorias.DIAS_PARA_DESFAZER} dias.")

        secao("Só o que veio do extrato")
        texto("Sai o que você importou do PDF. Os gastos dos avisos ficam.")
        opcao(Livro.ensaiarApagar(this, tudo = false, agora), "Nada do extrato para apagar", { "Apagar ${gastos(it.quantos)} do extrato" }) { confirmar(it, tudo = false) }

        secao("Tudo")
        texto("Saem todos os gastos: os dos avisos, os do extrato e o salário lançado à mão. Saem também os valores que você digitou: o saldo, as faturas e o Guardado. As compras no crédito não voltam pelo PDF.")
        if (lugares > 0) por(CheckBox(this).apply {
            text = "Esquecer também os lugares que o app lembra ($lugares)"
            textSize = 15f
            setTextColor(Cores.TINTA)
            minHeight = p.dp(Pecas.TOQUE_DP)
            isChecked = esquecerLugares
            setOnCheckedChangeListener { _, sim -> esquecerLugares = sim }
        }, 4)
        opcao(Livro.ensaiarApagar(this, tudo = true, agora), "Nada para apagar", { if (it.quantos == 0) "Apagar o que você digitou" else "Apagar tudo (${gastos(it.quantos)})" }) { confirmar(it, tudo = true) }

        secao("O que fica")
        texto("Os e-mails no seu Gmail continuam lá. Na planilha, as linhas ficam guardadas, mas deixam de contar. O que foi digitado direto na planilha continua nos totais.")
    }

    private fun opcao(r: ResumoApagar?, vazio: String, nome: (ResumoApagar) -> String, acao: (ResumoApagar) -> Unit) {
        botao(r?.let { nome(it) } ?: vazio) { r?.let(acao) }.isEnabled = r != null
    }

    private fun confirmar(r: ResumoApagar, tudo: Boolean) {
        val frases = listOfNotNull(
            if (r.temSalario) "O Salário também sai, e o mês passa a contar do dia 1º." else null,
            if (r.temGuardado && r.quantos > 0) "O valor do Guardado também sai." else null,
            if (r.temSaldo && r.quantos > 0) "O saldo e as faturas que você digitou também saem." else null,
            if (!tudo && Livro.ler(this).livre(TelaGastos.agora()).digitado != null) "O Livre volta ao saldo que você digitou, até você colocar o extrato de novo." else null,
            if (!tudo && Livro.ler(this).guardado(TelaGastos.agora()).valor != null) "O Guardado volta ao valor que você digitou, até você colocar o extrato de novo." else null,
            if (r.temParcelas) "As parcelas que ainda vencem também saem dos totais." else null,
            if (tudo && esquecerLugares) "O app esquece os lugares e volta a perguntar a categoria." else null,
            "Dá para desfazer por ${LivroCategorias.DIAS_PARA_DESFAZER} dias, na Lista de gastos, até você guardar outro extrato.",
        )
        AlertDialog.Builder(this)
            .setTitle(if (r.quantos == 0) "Apagar o que você digitou?" else "Apagar ${gastos(r.quantos)}" + if (tudo) "?" else " do extrato?")
            .setMessage((if (r.quantos > 0) frases else listOf("Saem o saldo, as faturas e o valor do Guardado.") + frases).joinToString("\n\n"))
            .setPositiveButton(if (r.quantos == 0) "Apagar" else "Apagar ${r.quantos}") { _, _ -> apagar(tudo) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun apagar(tudo: Boolean) {
        try {
            Livro.apagar(this, tudo, lugares = tudo && esquecerLugares, TelaGastos.agora())
        } catch (e: IOException) {
            // A gravação é uma só: ou saiu tudo, ou nada.
            Toast.makeText(this, Livro.SEM_GRAVAR, Toast.LENGTH_LONG).show()
            return desenhar()
        }
        startActivity(TelaLista.depoisDeApagar(this))
        finish()
    }

    private fun gastos(n: Int) = if (n == 1) "1 gasto" else "$n gastos"

    private companion object { const val ESQUECER = "esquecer" }
}
