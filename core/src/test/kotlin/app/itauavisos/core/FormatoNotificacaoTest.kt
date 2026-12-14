package app.itauavisos.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FormatoNotificacaoTest {
    private val aparelho = Aparelho("0.3.12", "OS", 14, "m", true, true, true, true, true, true, true)

    private fun f(template: String? = "android.app.Notification\$BigTextStyle", chaves: Collection<String> = listOf("android.text", "android.title"), resumo: Boolean = false, canal: String? = "avisos") =
        FormatoNotificacao.de(template, chaves, resumo, canal)

    @Test fun `guarda so o nome curto do template, chaves em ordem e canal`() {
        val x = f(chaves = listOf("android.title", "android.text", "android.title"))
        assertEquals("BigTextStyle", x.template)
        assertEquals(listOf("android.text", "android.title"), x.chaves)
        assertEquals("avisos", x.canal)
        assertEquals("sem_template", f(template = null).template)
        assertEquals("sem_canal", f(canal = "").canal)
    }

    @Test fun `nome estranho vira codigo simples e curto`() {
        val x = f(chaves = listOf("minha chave com espaço e R$ 45,90"), canal = "canal com texto\nde aviso " + "x".repeat(200))
        assertTrue(x.chaves.single().none { it == ' ' || it == ',' || it == '\n' })
        assertTrue(x.canal.length <= 60)
        assertFalse(x.canal.contains('\n'))
    }

    @Test fun `registro conta por formato, grava e recarrega`() {
        val r = RegistroAvisos()
        r.anotarFormato(f(), 1_000)
        r.anotarFormato(f(), 2_000)
        r.anotarFormato(f(template = "android.app.Notification\$InboxStyle", resumo = true), 3_000)
        assertEquals(2, r.formatos.size)
        val volta = RegistroAvisos.deTexto(r.paraTexto())
        assertEquals(r.formatos, volta.formatos)
        val grande = volta.formatos.first { it.formato.template == "BigTextStyle" }
        assertEquals(2, grande.vezes)
        assertEquals(1_000L, grande.primeiraMs)
        assertEquals(2_000L, grande.ultimaMs)
    }

    @Test fun `numero de formatos diferentes tem limite`() {
        val r = RegistroAvisos()
        repeat(500) { r.anotarFormato(f(canal = "canal$it"), it.toLong()) }
        assertTrue(r.formatos.size <= RegistroAvisos.LIMITE_FORMATOS)
    }

    @Test fun `diagnostico lista o formato sem conteudo de aviso`() {
        val r = RegistroAvisos()
        r.anotarFormato(f(), 1_000)
        val rel = Diagnostico.relatorio(r, aparelho, 2_000_000_000_000L)
        val linha = rel.lines().first { it.startsWith("formato_notificacao:") }
        assertTrue(linha.contains("template=BigTextStyle"), linha)
        assertTrue(linha.contains("extras=android.text,android.title"), linha)
        assertTrue(linha.contains("resumo=nao"), linha)
        assertTrue(linha.contains("canal=avisos"), linha)
        assertTrue(linha.contains("lidas=1"), linha)
    }
}
