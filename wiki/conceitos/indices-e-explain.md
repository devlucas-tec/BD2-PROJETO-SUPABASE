---
type: "Conceito"
title: "Índices e EXPLAIN"
description: "O índice (id_categoria, preco) e um COUNT separado levaram a página por preço de 37,3 ms para 0,22 ms."
tags: ["indice", "explain", "desempenho"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "s19"
    resource: "../../src/main/sql/19_indice_vitrine.sql"
    title: "19_indice_vitrine.sql"
  - id: "exp"
    resource: "../../docs/explain-vitrine.sql"
    title: "docs/explain-vitrine.sql"
  - id: "des"
    resource: "../../docs/desempenho.md"
    title: "docs/desempenho.md"
---

# Índices e EXPLAIN

A vitrine filtra por categoria e ordena por preço. Sem índice, o banco lê a categoria inteira e
ordena em memória. O índice composto `idx_produto_categoria_preco (id_categoria, preco)` entrega
as linhas já na ordem, e o `LIMIT` para cedo[^s19].

# O total que anulava o índice

A primeira versão pedia o total com `count(*) OVER ()` na mesma consulta. Para contar, o banco
precisa ler todas as linhas da categoria, e o índice deixava de ajudar. O total passou a vir de um
`COUNT` separado[^des].

# Como medir

`docs/explain-vitrine.sql` cria 200 mil produtos de teste e roda `EXPLAIN (ANALYZE, BUFFERS)`
antes e depois[^exp]. O que olhar no plano:

* `Seq Scan` + `Sort` = leitura completa; `Index Scan` = acesso pelo índice;
* `actual time` e `rows` reais, não só o custo estimado;
* `Buffers: shared hit/read`: páginas lidas do cache do banco e do disco.

Resultado: 37,3 ms para 0,22 ms na página por preço.

Índices de chave estrangeira (`idx_produto_vendedor`, `idx_produto_categoria`) existem desde o
script 02: o PostgreSQL não cria índice para FK sozinho.

[^s19]: [19_indice_vitrine.sql](../../src/main/sql/19_indice_vitrine.sql)
[^exp]: [docs/explain-vitrine.sql](../../docs/explain-vitrine.sql)
[^des]: [docs/desempenho.md](../../docs/desempenho.md)
