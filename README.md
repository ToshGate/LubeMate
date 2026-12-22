<h1 align="center">LubeMate</h1>

<p align="center">Cliente Android leve e moderno para o <a href="https://lubelogger.com">LubeLogger</a>, o registo self-hosted de manutenção e combustível dos teus veículos.</p>

<p align="center">
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Versão" src="https://img.shields.io/badge/versão-3.2.1-blue">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white">
  <img alt="LubeLogger" src="https://img.shields.io/badge/LubeLogger-API-F2B705">
  <img alt="Licença MIT" src="https://img.shields.io/badge/licença-MIT-green">
  <img alt="Desenvolvido com IA" src="https://img.shields.io/badge/desenvolvido%20com-IA-orange">
</p>

<p align="center">
  <img src="docs/screenshots/historico.png" width="230" alt="Histórico">
  <img src="docs/screenshots/relatorios.png" width="230" alt="Relatórios">
  <img src="docs/screenshots/abastecimento.png" width="230" alt="Novo abastecimento">
</p>
<p align="center">
  <img src="docs/screenshots/lembretes.png" width="230" alt="Lembretes">
  <img src="docs/screenshots/ligacao.png" width="230" alt="Ligação ao servidor">
  <img src="docs/screenshots/relatorios-escuro.png" width="230" alt="Tema escuro">
</p>

## Funcionalidades

- **Histórico:** todos os registos do veículo numa lista por mês, com totais, filtro por categoria e pesquisa que ignora maiúsculas e acentos.
- **Registos:** abastecimentos, manutenções, reparações, melhorias, impostos e quilómetros. Podes criar, editar e apagar, com:
  - vírgula automática nos valores (2223 → 22,23) e total calculado a partir da quantidade e do preço por litro;
  - fotografias da câmara ou da galeria;
  - campos personalizados do LubeLogger, com validação dos obrigatórios;
  - rascunhos, para sair a meio e continuar mais tarde.
- **Relatórios:** gasto total, custo por quilómetro, consumo médio e preço médio por litro. Os gráficos mostram gastos, distância e consumo; tocar num mês destaca-o em todos.
- **Lembretes:** por data, por quilómetros ou por ambos, com notificação quando ficam urgentes ou em atraso.
- **Sem rede:** a app mostra os últimos dados recebidos e guarda o que registares em «Por enviar», até a ligação voltar.
- **Vários veículos**, com fotografia, matrícula e um conta-quilómetros mecânico no cabeçalho.
- **Autenticação do proxy:** suporte para servidores atrás da Cloudflare Access (service token) ou de um proxy que exija cabeçalhos próprios. A app distingue quando é o proxy a recusar o pedido.
- **Privacidade:**
  - as credenciais ficam só no telemóvel, encriptadas com o Android Keystore;
  - o registo de diagnóstico guarda o tipo de pedido, o código e o tempo, nunca chaves, segredos ou endereços.
- Tema claro e escuro, atalhos no ícone (Abastecer, Manutenção, Quilómetros, Lembrete) e interface em português de Portugal.

## Requisitos

- Android 8.0 (API 26) ou superior.
- Um servidor LubeLogger acessível a partir do telemóvel.
- Uma **chave API**, criada nas definições do LubeLogger. **Viewer** só permite ver, **Editor** permite criar e editar, e **Manager** permite também apagar. Também podes entrar com utilizador e palavra-passe, exceto em contas com SSO.

## Instalação

1. Descarrega `LubeMate-3.2.1.apk` na página [Releases](../../releases).
2. Abre o ficheiro no telemóvel e permite a instalação de apps desta origem, se for pedido.
3. Na primeira abertura, indica o endereço do servidor (por exemplo `https://exemplo.pt` ou `http://192.168.1.x:8080`) e a chave API.

### Servidor atrás da Cloudflare Access

1. Na Cloudflare, em *Zero Trust → Access controls → Service credentials → Service Tokens*, cria um service token. Guarda o **Client Secret**, porque só é mostrado uma vez.
2. Na aplicação Access do LubeLogger, junta uma política com a ação **Service Auth** que inclua esse token.
3. Na app, em *Autenticação do proxy* (no login ou em *Mais → Ligação ao servidor*), escolhe **Cloudflare** e cola o Client ID e o Client Secret.

A autenticação no LubeLogger não muda. Um proxy com autenticação Basic (por exemplo uma *access list* do Nginx Proxy Manager) não é compatível; usa antes a Cloudflare Access ou cabeçalhos personalizados.

## Compilar

Requer JDK 17 ou superior e o Android SDK (API 35).

```bash
./gradlew assembleDebug
```

Para uma versão assinada, cria um `keystore.properties` na raiz (fica fora do git) com `storeFile`, `storePassword`, `keyAlias` e `keyPassword`, e corre `./gradlew assembleRelease`. Sem esse ficheiro, a versão release é assinada com a chave de debug.

### Testes

- `./gradlew testReleaseUnitTest` corre os testes unitários.
- `./gradlew recordPaparazziDebug` desenha os ecrãs com dados inventados. `ReadmeScreensTest` gera as capturas deste README.
- `ProxyAuthIntegrationTest` corre contra um LubeLogger real com `scripts/fake_access.py` à frente, que imita a Cloudflare Access. As variáveis necessárias estão descritas no próprio teste; sem elas, é ignorado.

## Limitações

- A API do LubeLogger não permite associar um lembrete a um registo nem ler ou definir a repetição dos lembretes. Isso faz-se no site; editar um lembrete na app mantém a repetição.
- Os veículos são criados e editados no LubeLogger.
- Notas, planeador, inventário e inspeções ficam na interface web.

## Créditos

- [LubeLogger](https://github.com/hargata/lubelog) (MIT). A LubeMate é um cliente independente e não é afiliada ao projeto. O ícone da app é o do LubeLogger, © 2024 Hargata Softworks, usado ao abrigo da [licença MIT](LUBELOGGER_LICENSE.txt).
- Letra [Barlow](https://fonts.google.com/specimen/Barlow) ([SIL Open Font License](FONT_LICENSE_OFL.txt)).
- Ícones [Material Icons](https://fonts.google.com/icons) (Apache 2.0).

## Aviso

Esta app foi desenvolvida com a ajuda de inteligência artificial e testada pelo autor. Usa-a por tua conta e risco e mantém cópias de segurança do teu servidor LubeLogger.

## Licença

[MIT](LICENSE) © 2026 ToshGate
