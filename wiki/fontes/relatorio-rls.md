---
type: "Fonte"
title: "Relatório de testes de RLS"
description: "Matriz de permissões por tabela e papel, com os problemas que os testes encontraram."
tags: ["rls", "testes"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "rel"
    resource: "../../docs/relatorio-rls.md"
    title: "docs/relatorio-rls.md"
  - id: "mat"
    resource: "../../docs/testes-rls.sql"
    title: "docs/testes-rls.sql"
---

# Relatório de testes de RLS

`docs/testes-rls.sql` roda como `app_ecommerce` e testa, para cada tabela e papel (anônimo,
cliente, outro cliente, vendedor, outro vendedor, ADMIN), `SELECT`, `INSERT`, `UPDATE` e
`DELETE`[^mat]. O relatório registra 243 casos[^rel].

Problemas que os testes encontraram e as correções:

* recursão entre as policies de `pedido` e `item_pedido`;
* `carrinho` e `item_carrinho` sem `NULLIF`;
* cliente sem permissão para baixar estoque;
* pedido fechado reescrito pelo cliente.

Lição: um bloco de validação rodado no SQL Editor não prova nada, porque `postgres` tem
`BYPASSRLS`. Veja [Row Level Security](../conceitos/row-level-security.md) e
[Pedido fechado e gatilhos](../conceitos/pedido-fechado-e-gatilhos.md).

[^rel]: [docs/relatorio-rls.md](../../docs/relatorio-rls.md)
[^mat]: [docs/testes-rls.sql](../../docs/testes-rls.sql)
