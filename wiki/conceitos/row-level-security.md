---
type: "Conceito"
title: "Row Level Security (RLS)"
description: "O PostgreSQL filtra as linhas de cada tabela por usuário e papel, então a API não é a única barreira."
tags: ["rls", "postgresql", "seguranca"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "s03"
    resource: "../../src/main/sql/03_rls_categoria_produto.sql"
    title: "03_rls_categoria_produto.sql"
  - id: "s09"
    resource: "../../src/main/sql/09_rls_carrinho_item_carrinho.sql"
    title: "09_rls_carrinho_item_carrinho.sql"
  - id: "s01"
    resource: "../../src/main/sql/01_grants_app_ecommerce.sql"
    title: "01_grants_app_ecommerce.sql"
  - id: "rel"
    resource: "../../docs/relatorio-rls.md"
    title: "Relatório de testes de RLS"
---

# Row Level Security (RLS)

Com RLS, cada tabela recebe *policies*: expressões que o banco avalia para cada linha antes de
devolvê-la (`USING`) ou de aceitá-la numa escrita (`WITH CHECK`). Um `SELECT * FROM pedido` sem
`WHERE` devolve só os pedidos que o usuário da transação pode ver.

# Como o projeto aplica

* **ENABLE e FORCE.** Toda tabela recebe `ENABLE ROW LEVEL SECURITY` e `FORCE ROW LEVEL SECURITY`.
  O `FORCE` submete às policies também o dono da tabela[^s03].
* **Role sem BYPASSRLS.** A aplicação conecta como `app_ecommerce`, que não tem `BYPASSRLS`. O
  `postgres` do SQL Editor tem, por isso um teste rodado ali passa mesmo com a policy errada[^s09][^s01].
* **Leitura de vitrine é pública.** `categoria`, `produto`, `avaliacao` e `produto_imagem` têm
  `SELECT` para todos; a escrita é do dono ou do ADMIN[^s03].
* **Dado pessoal é do dono.** `endereco`, `carrinho`, `pedido` e `pagamento` só aparecem para o
  cliente dono e o ADMIN. O vendedor não vê o pagamento, nem em pedidos com produtos dele.
* **Quem é o usuário** vem de duas variáveis da transação, `app.usuario_id` e `app.usuario_role`.
  Veja [Contexto de sessão do RLS](./contexto-de-sessao-rls.md).

# Armadilhas encontradas nos laboratórios

* Policies que consultam uma à outra entram em recursão (erro `42P17`). A saída foi uma função
  `SECURITY DEFINER`; veja [Funções SECURITY DEFINER](./funcoes-security-definer.md).
* Uma policy não enxerga a linha antiga num `UPDATE`. Regras de transição de estado precisam de
  gatilho; veja [Pedido fechado e gatilhos](./pedido-fechado-e-gatilhos.md).
* A matriz de testes por papel e tabela fica em [Relatório de testes de RLS](../fontes/relatorio-rls.md)[^rel].

[^s03]: [03_rls_categoria_produto.sql](../../src/main/sql/03_rls_categoria_produto.sql)
[^s09]: [09_rls_carrinho_item_carrinho.sql](../../src/main/sql/09_rls_carrinho_item_carrinho.sql)
[^s01]: [01_grants_app_ecommerce.sql](../../src/main/sql/01_grants_app_ecommerce.sql)
[^rel]: [Relatório de testes de RLS](../../docs/relatorio-rls.md)
