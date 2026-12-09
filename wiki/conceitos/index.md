# Conceitos

Os conceitos de Banco de Dados II tratados nos laboratórios, cada um ligado ao código e aos scripts que o aplicam.

* [Autenticação com JWT](./autenticacao-jwt.md) - O login devolve um JWT assinado; o filtro valida o token e alimenta o contexto de RLS.
* [Bloqueio otimista](./bloqueio-otimista.md) - Cada produto tem uma versão; o UPDATE só grava se a versão lida ainda for a atual, senão 409.
* [Cache-aside com Redis](./cache-aside-redis.md) - O detalhe de produto é lido do Redis primeiro e do banco na falta; a chave é apagada após o commit.
* [Checkout transacional e ACID](./checkout-transacional-acid.md) - Pedido, itens, baixa de estoque e limpeza do carrinho acontecem numa única transação.
* [Contexto de sessão do RLS](./contexto-de-sessao-rls.md) - Cada transação grava o usuário e o papel com set_config local, e as policies os leem com NULLIF.
* [Funções SECURITY DEFINER](./funcoes-security-definer.md) - Funções que rodam como o dono para fazer uma operação estreita que o RLS do usuário não permitiria.
* [Índices e EXPLAIN](./indices-e-explain.md) - O índice (id_categoria, preco) e um COUNT separado levaram a página por preço de 37,3 ms para 0,22 ms.
* [JDBC puro, DAOs e transações](./jdbc-dao-e-transacoes.md) - A persistência usa JDBC sem JPA: cada operação roda numa transação explícita com contexto de RLS.
* [Object store S3 e URLs pré-assinadas](./object-store-s3.md) - As imagens vão direto do cliente para o bucket; o banco guarda só a chave e a API assina URLs.
* [Pedido fechado e gatilhos](./pedido-fechado-e-gatilhos.md) - Um gatilho BEFORE UPDATE impede o cliente de reescrever um pedido depois do checkout.
* [Pool de conexões e tempos limite](./pool-de-conexoes.md) - O HikariCP reaproveita conexões e corta esperas em 2 s, o que permite servir a cópia reserva rápido.
* [Row Level Security (RLS)](./row-level-security.md) - O PostgreSQL filtra as linhas de cada tabela por usuário e papel, então a API não é a única barreira.
* [Vitrine resiliente e CAP](./vitrine-resiliente-e-cap.md) - A vitrine escolhe disponibilidade com uma cópia reserva marcada como desatualizada; escritas escolhem consistência.
