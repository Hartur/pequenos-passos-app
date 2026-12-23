/**
 * E-mail passado de uma tela de acesso para a seguinte (do cadastro ou do login para a confirmação, do
 * pedido de recuperação para a redefinição), no lugar do estado de navegação do Angular. Fica só em
 * memória: nada vai para a URL nem para o armazenamento do navegador.
 */
let handoffEmail = "";

export function setHandoffEmail(email: string): void {
  handoffEmail = email;
}

export function getHandoffEmail(): string {
  return handoffEmail;
}
