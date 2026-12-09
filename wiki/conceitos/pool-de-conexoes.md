---
type: "Conceito"
title: "Pool de conexões e tempos limite"
description: "O HikariCP reaproveita conexões e corta esperas em 2 s, o que permite servir a cópia reserva rápido."
tags: ["pool", "hikaricp", "desempenho", "issue-42"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "dc"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/util/DatabaseConnection.java"
    title: "DatabaseConnection.java"
  - id: "des"
    resource: "../../docs/desempenho.md"
    title: "docs/desempenho.md"
  - id: "env"
    resource: "../../.env.example"
    title: ".env.example"
---

# Pool de conexões e tempos limite

Abrir uma conexão PostgreSQL custa TCP, TLS e autenticação. O `DriverManager` abria uma por
operação e era o maior custo de latência. O HikariCP mantém conexões abertas e as empresta[^dc].

# Configuração

| Variável | Padrão | Papel |
| :--- | ---: | :--- |
| `DB_POOL_SIZE` | 10 | Conexões no pool |
| `DB_POOL_TIMEOUT_MS` | 2000 | Espera máxima por uma conexão livre |
| `DB_CONNECT_TIMEOUT_S` | 2 | Tempo para abrir a conexão |
| `DB_SOCKET_TIMEOUT_S` | 5 | Leitura no socket |
| `DB_STATEMENT_TIMEOUT_MS` | 2000 | `statement_timeout` local de cada transação |

`DB_POOL=false` volta ao `DriverManager`, para comparar[^env].

# Cuidados

* **`prepareThreshold=0`:** o pooler em modo transação (porta 6543) não suporta *prepared
  statements* do lado do servidor; sem isso aparece "prepared statement S_1 already exists".
* **Contexto de RLS não vaza**, porque o `set_config` é local à transação. Veja
  [Contexto de sessão do RLS](./contexto-de-sessao-rls.md).
* **Falha vira 503**, nunca 500: tempo esgotado no pool, SQLState `08*` e `57014`.

Resultado: p95 da vitrine de 128,5 ms para 57,9 ms só com pool e índice[^des].

[^dc]: [DatabaseConnection.java](../../src/main/java/br/edu/ifpb/es/daw/util/DatabaseConnection.java)
[^des]: [docs/desempenho.md](../../docs/desempenho.md)
[^env]: [.env.example](../../.env.example)
