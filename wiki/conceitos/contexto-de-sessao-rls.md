---
type: "Conceito"
title: "Contexto de sessão do RLS"
description: "Cada transação grava o usuário e o papel com set_config local, e as policies os leem com NULLIF."
tags: ["rls", "jdbc", "pooler", "supavisor"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "s04"
    resource: "../../src/main/sql/04_fix_rls_identidade.sql"
    title: "04_fix_rls_identidade.sql"
  - id: "tda"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/dao/TransactionalDataAccess.java"
    title: "TransactionalDataAccess.java"
  - id: "pool"
    resource: "../../src/test/java/br/edu/ifpb/es/daw/dao/PoolContextoIntegrationTest.java"
    title: "PoolContextoIntegrationTest.java"
---

# Contexto de sessão do RLS

As policies precisam saber quem está consultando. O projeto não usa o usuário do banco para isso:
todos conectam como `app_ecommerce`. Cada transação grava a identidade em duas variáveis (GUCs):

```sql
SELECT set_config('app.usuario_id', ?, true), set_config('app.usuario_role', ?, true);
```

O terceiro argumento `true` torna o valor **local à transação**: some no `COMMIT` ou no `ROLLBACK`.
Quem faz isso é o `TransactionalDataAccess`, logo depois de abrir a transação, com os dados que
vieram do JWT[^tda].

# Por que NULLIF

Sob o pooler do Supabase (Supavisor, porta 6543) o mesmo backend atende várias transações. Uma
variável nunca tocada devolve `NULL`; depois do primeiro `set_config` ela volta para `''`. Uma
requisição anônima herdava o `''` e o cast `''::bigint` levantava `22P02` em vez de negar o
acesso[^s04]. Toda policy usa então:

```sql
nullif(current_setting('app.usuario_id', true), '')::bigint
```

# Contexto não vaza entre requisições

Com um pool de conexões, a mesma conexão física passa por usuários diferentes. Como o
`set_config` é local, nada sobra para a próxima transação. O teste `PoolContextoIntegrationTest`
alterna usuários numa única conexão e confere isso[^pool]. Veja
[Pool de conexões e tempos limite](./pool-de-conexoes.md).

[^s04]: [04_fix_rls_identidade.sql](../../src/main/sql/04_fix_rls_identidade.sql)
[^tda]: [TransactionalDataAccess.java](../../src/main/java/br/edu/ifpb/es/daw/dao/TransactionalDataAccess.java)
[^pool]: [PoolContextoIntegrationTest.java](../../src/test/java/br/edu/ifpb/es/daw/dao/PoolContextoIntegrationTest.java)
