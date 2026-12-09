---
type: "Fonte"
title: "Medições de desempenho"
description: "Antes e depois do pool, do índice e do cache, e o comportamento com o banco e o Redis fora do ar."
tags: ["desempenho", "medicao"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "des"
    resource: "../../docs/desempenho.md"
    title: "docs/desempenho.md"
---

# Medições de desempenho

Medições locais com 8 requisições concorrentes[^des]:

| Medida | Antes | Depois |
| :--- | ---: | ---: |
| Vitrine, p95 | 128,5 ms | 37,2 ms |
| Vitrine, req/s | 85 | 432 |
| Detalhe, p95 | 82,7 ms | 26,0 ms |
| Página por preço (`EXPLAIN ANALYZE`, 200 mil produtos) | 37,3 ms | 0,22 ms |

"Antes" é `DriverManager` sem cache nem índice; "depois" é HikariCP, índice e Redis.

Banco, Redis e API estavam na mesma máquina; no Supabase a latência de rede aumenta os tempos.
Conceitos: [Pool](../conceitos/pool-de-conexoes.md), [Índices](../conceitos/indices-e-explain.md),
[Cache-aside](../conceitos/cache-aside-redis.md), [Vitrine e CAP](../conceitos/vitrine-resiliente-e-cap.md).

[^des]: [docs/desempenho.md](../../docs/desempenho.md)
