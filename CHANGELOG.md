# Changelog

Todas as alterações relevantes da LubeMate.

## [3.2.1] — 2026-12-11

### Corrigido
- No login, os campos ficavam espremidos e sobrepostos ao abrir a «Autenticação do proxy». A página passou a fazer scroll.

## [3.2] — 2026-12-11

### Adicionado
- **Autenticação do proxy:** suporte para a Cloudflare Access (service token com Client ID e Client Secret) e para cabeçalhos personalizados.
- Ecrã *Mais → Ligação ao servidor*, para mudar o endereço e o proxy sem terminar a sessão. «Testar e guardar» só guarda depois de o servidor responder.
- Mensagens próprias quando é o proxy a recusar o pedido, em vez de culpar a chave API.
- Registo de diagnóstico, sem chaves, segredos ou endereços.

### Alterado
- A app passou a ser assinada com uma chave própria. Não instala por cima da 3.1 ou anterior.

### Corrigido
- As credenciais deixaram de poder seguir com o pedido de uma imagem alojada noutro servidor.

### Removido
- Autenticação Basic do proxy, introduzida na 3.1.

## [3.1] — 2026-12-02

### Adicionado
- Credenciais de proxy com autenticação Basic.

## [3.0.1] — 2026-12-02

### Alterado
- Trocar de veículo faz-se só pelas setas do cabeçalho ou em *Mais*.

## [3.0] — 2026-12-02

### Adicionado
- Uso sem rede, com os últimos dados recebidos e a fila «Por enviar».
- Notificações de lembretes urgentes ou em atraso.
- Campos personalizados do LubeLogger e validação dos campos obrigatórios.
- Pesquisa no histórico e atalhos no ícone.
- Credenciais encriptadas com o Android Keystore.

## [2.6] — 2026-12-02

### Adicionado
- Vírgula automática nos valores e rascunhos de registos e lembretes.

### Corrigido
- As fotografias de um registo não guardado apareciam no registo seguinte.

## [2.5] — 2026-12-02

### Alterado
- A app passou a usar o ícone do LubeLogger (centrado na 2.5.1).

## [2.4] — 2026-12-02

### Adicionado
- O mês escolhido num gráfico fica destacado em todos, e os indicadores passam a ser desse mês.

## [2.3] — 2026-12-01

### Adicionado
- Gráfico da distância percorrida por mês.

## [2.2] — 2026-12-01

### Adicionado
- Opção para ocultar as leituras de quilómetros criadas automaticamente pelo LubeLogger.

## [2.1] — 2026-12-01

### Adicionado
- Criar, editar e apagar lembretes.
- Fotografias nos registos.

### Corrigido
- As listas passaram a manter a posição.

## [2.0] — 2026-12-01

### Adicionado
- Navegação inferior com Histórico, Relatórios, «+», Lembretes e Mais.
- Relatórios com gráficos de gastos e de consumo.

## [1.2] — 2026-12-01

### Adicionado
- Cabeçalho que encolhe ao percorrer a lista.

## [1.1] — 2026-12-01

### Alterado
- Novo visual, com conta-quilómetros mecânico e matrícula.

## [1.0] — 2026-12-01

- Primeira versão.
