# Audiqta

Aplicativo Android para registrar e consultar preços de produtos em diferentes mercados.

## O que já funciona

- Cadastro de produto, preço e mercado.
- Quantidade por produto e cálculo automático do subtotal e total da compra.
- Leitura da etiqueta pela câmera em resolução completa, juntando as linhas do nome do produto e priorizando o preço em destaque; confira os campos antes de salvar.
- Busca por nome de produto ou mercado.
- Lista com data do registro e opção para excluir.
- Botão para finalizar a lista e conferir os produtos e o total calculado da compra.
- Dados salvos em um banco SQLite local no aparelho, sem precisar de conta ou internet.
- Importação automática dos registros da primeira versão para o banco local.

## Abrir no Android Studio

1. Abra esta pasta (`Projetos`) no Android Studio.
2. Aguarde a sincronização do Gradle e a instalação das dependências.
3. Selecione um emulador ou conecte um aparelho Android e pressione **Run**.

Requisitos do projeto: Android Studio com JDK 17 e Android SDK 35. O projeto usa Gradle Kotlin DSL; o Android Studio pode gerar o Gradle Wrapper ao abrir, caso ainda não exista.
