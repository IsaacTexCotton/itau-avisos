#!/usr/bin/env python3
"""Faz app/src/test/resources/extrato-inventado.pdf: um extrato INVENTADO no desenho das colunas do Itaú, para os testes do app.

Precisa do reportlab e de uma fonte TrueType livre (caminho no 1º argumento). Cada letra é desenhada sozinha e as linhas saem fora de ordem,
porque é assim que o texto do PDF do banco aparece. Nada aqui veio de um extrato de verdade.
"""
import os
import random
import sys

from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.pdfgen import canvas

LARGURA, ALTURA = 595, 842
COLUNAS = {"data": 40, "tipo": 105, "descricao": 250, "valor": 470, "saldo": 555}
NOVEMBRO = [("%02d/11/2026" % d, "COMPRA DÉBITO", "MERCADO EXEMPLO", "-10,00") for d in range(28, 10, -1)]
LINHAS = [
    ("05/12/2026", "", "", "", "2.755,00"),
    ("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-12,50"),
    ("05/12/2026", "COMPRA DÉBITO", "PADARIA EXEMPLO", "-12,50"),
    ("05/12/2026", "PIX ENVIADO", "MARINA EXEMPLO DA SILVA", "-80,00"),
    ("04/12/2026", "", "", "", "2.860,00"),
    ("04/12/2026", "SALÁRIO", "EMPRESA EXEMPLO LTDA", "2.900,00"),
    ("04/12/2026", "PAGAMENTO DE PIX QRCODE", "FARMÁCIA EXEMPLO", "-27,90"),
    ("04/12/2026", "ESTORNO DE COMPRA DÉBITO", "LOJA EXEMPLO", "57,90"),
    ("03/12/2026", "", "", "", "-70,00"),
    ("03/12/2026", "COMPRA DÉBITO", "LOJA EXEMPLO", "-57,90"),
    ("03/12/2026", "RESGATE", "COFRINHOS", "50,00"),
    ("30/11/2026", "", "", "", "-62,10"),
] + NOVEMBRO


def desenhar(caminho, fonte):
    pdfmetrics.registerFont(TTFont("Livre", fonte))
    c = canvas.Canvas(caminho, pagesize=(LARGURA, ALTURA), invariant=1)
    c.setTitle("extrato inventado")
    sorte = random.Random(3)
    letras = []

    def escrever(texto, x, y, tamanho=8, fim=False):
        if fim:
            x -= pdfmetrics.stringWidth(texto, "Livre", tamanho)
        for letra in texto:
            letras.append((letra, x, y, tamanho))
            x += pdfmetrics.stringWidth(letra, "Livre", tamanho)

    def cabecalho(y):
        for nome, coluna in (("Data", "data"), ("Lançamentos", "tipo"), ("Descrição", "descricao")):
            escrever(nome, COLUNAS[coluna], y)
        escrever("Valor (R$)", COLUNAS["valor"], y, fim=True)
        escrever("Saldo (R$)", COLUNAS["saldo"], y, fim=True)

    def linha(l, y):
        escrever(l[0], COLUNAS["data"], y)
        escrever(l[1], COLUNAS["tipo"], y)
        escrever(l[2], COLUNAS["descricao"], y)
        escrever(l[3], COLUNAS["valor"], y, fim=True)
        if len(l) > 4:
            escrever(l[4], COLUNAS["saldo"], y, fim=True)

    def fechar_pagina():
        sorte.shuffle(letras)
        for letra, x, y, tamanho in letras:
            c.setFont("Livre", tamanho)
            c.drawString(x, y, letra)
        letras.clear()
        c.showPage()

    escrever("extrato conta corrente", 40, 790, 14)
    escrever("período de visualização: 01/11/2026 até 05/12/2026", 40, 770)
    escrever("emitido em: 05/12/2026 às 18:00:00", 40, 756)
    escrever("Lançamentos futuros", 40, 730, 11)
    escrever("Saídas futuras", 40, 714, 9)
    cabecalho(698)
    linha(("20/12/2026", "SAÍDA APLIC AUTOMAT", "COFRINHOS", "-50,00"), 682)
    escrever("Lançamentos", 40, 650, 11)
    cabecalho(634)
    y = 618
    for i, l in enumerate(LINHAS):
        if i == 20:
            fechar_pagina()
            cabecalho(790)
            y = 774
        linha(l, y)
        y -= 18
    fechar_pagina()
    c.save()


if __name__ == "__main__":
    aqui = os.path.dirname(os.path.abspath(__file__))
    desenhar(os.path.join(aqui, "../app/src/test/resources/extrato-inventado.pdf"), sys.argv[1])
