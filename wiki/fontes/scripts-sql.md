---
type: "Fonte"
title: "Scripts SQL 01 a 20"
description: "Resumo dos scripts de DDL, RLS e funções, na ordem em que devem ser aplicados."
tags: ["sql", "ddl", "migracao"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "dir"
    resource: "../../src/main/sql/"
    title: "src/main/sql/"
---

# Scripts SQL 01 a 20

Os scripts ficam em `src/main/sql/` e são aplicados em ordem[^dir]. Correções usam `ALTER POLICY`
e `CREATE OR REPLACE` em scripts novos, em vez de editar os aplicados.

| Scripts | Conteúdo | Conceito |
| :--- | :--- | :--- |
| 01, 04 | Identidade (`usuario`, `admin`, `cliente`, `vendedor`), role `app_ecommerce`, correção `NULLIF` | [Contexto de sessão](../conceitos/contexto-de-sessao-rls.md) |
| 02, 03 | `categoria` e `produto` com RLS de vitrine | [RLS](../conceitos/row-level-security.md) |
| 05 | `cupom` e `avaliacao` | [RLS](../conceitos/row-level-security.md) |
| 06 a 10 | `carrinho`, `item_carrinho` e testes de isolamento | [RLS](../conceitos/row-level-security.md) |
| 11, 12 | `pedido`, `item_pedido`; quebra de recursão e baixa de estoque | [SECURITY DEFINER](../conceitos/funcoes-security-definer.md) |
| 13 | `endereco` | [RLS](../conceitos/row-level-security.md) |
| 14, 15 | `pagamento`, `entrega`, `devolucao` | [RLS](../conceitos/row-level-security.md) |
| 16 | Consulta de credenciais do login | [JWT](../conceitos/autenticacao-jwt.md) |
| 17 | Pedido fechado | [Gatilhos](../conceitos/pedido-fechado-e-gatilhos.md) |
| 18 | `produto.versao` | [Bloqueio otimista](../conceitos/bloqueio-otimista.md) |
| 19 | Índice da vitrine | [Índices](../conceitos/indices-e-explain.md) |
| 20 | `produto_imagem` | [Object store](../conceitos/object-store-s3.md) |

[^dir]: [src/main/sql/](../../src/main/sql/)
