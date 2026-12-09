---
okf_version: "0.3"
title: "Wiki de Banco de Dados II: JDBC, RLS e Supabase"
description: "Conhecimento dos laboratórios de BD2 sobre persistência JDBC, Row Level Security, transações, cache, object store e disponibilidade, mantido por LLM no formato OKF."
---

Wiki no padrão LLM Wiki: o LLM lê as fontes brutas do repositório (código, scripts SQL, relatórios)
e mantém estas páginas. As regras de manutenção estão em [AGENTS.md](./AGENTS.md); o histórico, em
[log.md](./log.md).

# Conceitos

* [Autenticação com JWT](./conceitos/autenticacao-jwt.md) - O login devolve um JWT assinado; o filtro valida o token e alimenta o contexto de RLS.
* [Bloqueio otimista](./conceitos/bloqueio-otimista.md) - Cada produto tem uma versão; o UPDATE só grava se a versão lida ainda for a atual, senão 409.
* [Cache-aside com Redis](./conceitos/cache-aside-redis.md) - O detalhe de produto é lido do Redis primeiro e do banco na falta; a chave é apagada após o commit.
* [Checkout transacional e ACID](./conceitos/checkout-transacional-acid.md) - Pedido, itens, baixa de estoque e limpeza do carrinho acontecem numa única transação.
* [Contexto de sessão do RLS](./conceitos/contexto-de-sessao-rls.md) - Cada transação grava o usuário e o papel com set_config local, e as policies os leem com NULLIF.
* [Funções SECURITY DEFINER](./conceitos/funcoes-security-definer.md) - Funções que rodam como o dono para fazer uma operação estreita que o RLS do usuário não permitiria.
* [Índices e EXPLAIN](./conceitos/indices-e-explain.md) - O índice (id_categoria, preco) e um COUNT separado levaram a página por preço de 37,3 ms para 0,22 ms.
* [JDBC puro, DAOs e transações](./conceitos/jdbc-dao-e-transacoes.md) - A persistência usa JDBC sem JPA: cada operação roda numa transação explícita com contexto de RLS.
* [Object store S3 e URLs pré-assinadas](./conceitos/object-store-s3.md) - As imagens vão direto do cliente para o bucket; o banco guarda só a chave e a API assina URLs.
* [Pedido fechado e gatilhos](./conceitos/pedido-fechado-e-gatilhos.md) - Um gatilho BEFORE UPDATE impede o cliente de reescrever um pedido depois do checkout.
* [Pool de conexões e tempos limite](./conceitos/pool-de-conexoes.md) - O HikariCP reaproveita conexões e corta esperas em 2 s, o que permite servir a cópia reserva rápido.
* [Row Level Security (RLS)](./conceitos/row-level-security.md) - O PostgreSQL filtra as linhas de cada tabela por usuário e papel, então a API não é a única barreira.
* [Vitrine resiliente e CAP](./conceitos/vitrine-resiliente-e-cap.md) - A vitrine escolhe disponibilidade com uma cópia reserva marcada como desatualizada; escritas escolhem consistência.

# Fontes e roteiros

* [Aplicar e validar no Supabase](./fontes/aplicar-no-supabase.md) - Passos para levar os scripts, o Redis e os buckets ao Supabase e comprovar o RLS lá.
* [Medições de desempenho](./fontes/desempenho.md) - Antes e depois do pool, do índice e do cache, e o comportamento com o banco e o Redis fora do ar.
* [Relatório de testes de RLS](./fontes/relatorio-rls.md) - Matriz de permissões por tabela e papel, com os problemas que os testes encontraram.
* [Roteiro de demonstração](./fontes/roteiro-de-demonstracao.md) - Sequência da coleção Postman que mostra RLS, bloqueio otimista, cache, object store e banco fora do ar.
* [Scripts SQL 01 a 20](./fontes/scripts-sql.md) - Resumo dos scripts de DDL, RLS e funções, na ordem em que devem ser aplicados.
