---
type: "Conceito"
title: "Bloqueio otimista"
description: "Cada produto tem uma versão; o UPDATE só grava se a versão lida ainda for a atual, senão 409."
tags: ["concorrencia", "versao", "issue-39"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "s18"
    resource: "../../src/main/sql/18_produto_versao.sql"
    title: "18_produto_versao.sql"
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
---

# Bloqueio otimista

**Problema: atualização perdida.** A e B abrem o mesmo produto. A salva o preço novo; B salva a
descrição nova com o preço que leu antes e desfaz a alteração de A sem saber[^s18].

# Decisão

A coluna `produto.versao` sobe a cada escrita, e quem edita informa a versão que leu:

```sql
UPDATE produto SET ..., versao = versao + 1
 WHERE id_produto = ? AND versao = ?
```

É *otimista* porque nada fica travado entre a leitura e a escrita do usuário; o custo só aparece
quando há conflito, raro num catálogo. O bloqueio pessimista (`SELECT ... FOR UPDATE`) seguraria
a linha enquanto o vendedor edita o formulário.

# Zero linhas tem três causas

Produto inexistente (404), RLS negou (403) ou versão velha (409). Uma sonda na mesma transação
separa as três, e o 409 devolve `versaoInformada` e `versaoAtual`[^readme].

Checkout e cancelamento também sobem a versão, porque mudam o estoque: um `PUT` montado antes de
uma venda não devolve ao produto o estoque antigo[^s18].

[^s18]: [18_produto_versao.sql](../../src/main/sql/18_produto_versao.sql)
[^readme]: [README do projeto](../../README.md)
