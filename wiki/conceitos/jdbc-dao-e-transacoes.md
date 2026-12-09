---
type: "Conceito"
title: "JDBC puro, DAOs e transações"
description: "A persistência usa JDBC sem JPA: cada operação roda numa transação explícita com contexto de RLS."
tags: ["jdbc", "dao", "transacao"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "tda"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/dao/TransactionalDataAccess.java"
    title: "TransactionalDataAccess.java"
  - id: "abs"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/dao/impl/AbstractDAOImpl.java"
    title: "AbstractDAOImpl.java"
  - id: "rm"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/dao/RowMapper.java"
    title: "RowMapper.java"
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
---

# JDBC puro, DAOs e transações

O projeto removeu JPA e Hibernate e acessa o banco com JDBC. O motivo é o RLS: o contexto precisa
ser gravado **na mesma transação** das consultas, e um ORM com cache de primeiro nível e
conexões próprias esconde esse controle[^readme].

# Peças

* **`TransactionalDataAccess`** abre a conexão, desliga o autocommit, grava o contexto de RLS e o
  `statement_timeout` local, roda o trabalho e faz `COMMIT` ou `ROLLBACK`[^tda].
* **DAOs** (`ProdutoDAO`, `PedidoDAO`...) declaram as operações. As implementações estendem
  `AbstractDAOImpl`, cujo contrato proíbe abrir `Connection` direto: todo SQL passa por
  `executeInTransaction`, para que o contexto de RLS seja gravado antes[^abs].
* **`RowMapper`** converte uma linha do `ResultSet` em entidade[^rm].
* Uma operação com vários passos usa uma única conexão do início ao fim. O checkout
  (`PedidoDAOImpl.checkout`) é o exemplo.

# Regras práticas

* Sempre `PreparedStatement` com parâmetros, nunca concatenação: evita SQL injection e deixa o
  driver tipar os valores.
* Zero linhas afetadas num `UPDATE` não é sucesso silencioso: pode ser RLS, registro inexistente
  ou versão velha. Veja [Bloqueio otimista](./bloqueio-otimista.md).
* O checkout completo está em [Checkout transacional e ACID](./checkout-transacional-acid.md).

[^tda]: [TransactionalDataAccess.java](../../src/main/java/br/edu/ifpb/es/daw/dao/TransactionalDataAccess.java)
[^abs]: [AbstractDAOImpl.java](../../src/main/java/br/edu/ifpb/es/daw/dao/impl/AbstractDAOImpl.java)
[^rm]: [RowMapper.java](../../src/main/java/br/edu/ifpb/es/daw/dao/RowMapper.java)
[^readme]: [README do projeto](../../README.md)
