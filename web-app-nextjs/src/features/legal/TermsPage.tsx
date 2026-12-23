import type { Metadata } from "next";
import Link from "next/link";
import { TERMS_VERSION } from "./terms-version";
import styles from "./TermsPage.module.css";

export const metadata: Metadata = { title: "Termos de Uso e Política de Privacidade | Pequenos Passos" };

/**
 * Termos de Uso e Política de Privacidade, com o mesmo texto de
 * `web-app/src/app/features/legal/terms-page/terms-page.html`. Ao mudar o texto, troque `TERMS_VERSION`.
 */
export function TermsPage() {
  return (
    <article className={styles.terms} aria-labelledby="terms-title">
      <Link className={styles.back} href="/cadastro">
        Voltar ao cadastro
      </Link>
      <h1 id="terms-title">Termos de Uso e Política de Privacidade</h1>
      <p className={styles.meta}>Versão {TERMS_VERSION}, em vigor desde 21 de dezembro de 2026.</p>

      <p className={styles.highlight}><strong>Resumo:</strong> o Pequenos Passos está em <strong>fase de testes</strong>. Seus dados podem ser apagados a qualquer momento, sem aviso. Você pode, a qualquer momento, baixar uma cópia dos seus dados e excluir a sua conta com tudo o que guardamos sobre você. Se estes termos mudarem, avisaremos por e-mail. Este resumo não substitui o texto completo abaixo.</p>

      <h2>1. Quem somos e aceite destes termos</h2>
      <p>O Pequenos Passos (“serviço”) é oferecido por HARTUR BARRETO BRITO CONSULTORIA EM TECNOLOGIA DA INFORMACAO LTDA, nome fantasia Trahur Software Development, inscrita no CNPJ sob o nº 44.386.703/0001-75, com sede em [ENDEREÇO] (“nós”). Para falar conosco sobre estes termos ou sobre os seus dados, escreva para <a href="mailto:atendimento@apppequenospassos.com.br">atendimento@apppequenospassos.com.br</a>.</p>
      <p>Ao marcar a opção de aceite e criar a sua conta, você declara que leu e concorda com estes Termos de Uso e com a Política de Privacidade, que formam um único documento. Se não concordar, não crie a conta. Guardamos a data e a versão do documento que você aceitou.</p>

      <h2>2. Fase de testes</h2>
      <ul>
        <li>O serviço está em <strong>fase de testes</strong> e é oferecido “no estado em que se encontra”. Ele pode apresentar erros, ficar fora do ar, mudar de funcionamento ou ser encerrado a qualquer momento.</li>
        <li><strong>Todos os dados, inclusive a sua conta, hábitos, metas e registros, podem ser apagados a qualquer momento, com ou sem aviso prévio.</strong> Os dados desta fase não serão necessariamente levados para uma versão definitiva do serviço.</li>
        <li>Não use o serviço como único lugar para guardar informações importantes para você. Se quiser guardar uma cópia, use a opção de baixar os seus dados (item 9).</li>
        <li>A assinatura premium usa <strong>pagamento simulado</strong>: nenhuma cobrança é feita e nenhum dado de pagamento é pedido. A simulação pode ser encerrada ou alterada a qualquer momento.</li>
      </ul>

      <h2>3. Sua conta</h2>
      <ul>
        <li>Para criar uma conta, você precisa ter <strong>18 anos ou mais</strong>.</li>
        <li>Informe um e-mail que seja seu e mantenha a sua senha em segredo. Você é responsável pelo que for feito com a sua conta. Se suspeitar de uso indevido, troque a senha e nos avise.</li>
        <li>Cada conta é pessoal e não pode ser vendida, cedida ou compartilhada.</li>
      </ul>

      <h2>4. O que o serviço é, e o que não é</h2>
      <ul>
        <li>O Pequenos Passos ajuda você a acompanhar hábitos e metas que <strong>você mesmo escolhe</strong>. Sugestões e conteúdos têm caráter apenas informativo e geral.</li>
        <li>O serviço <strong>não é aconselhamento médico, psicológico, nutricional, físico ou profissional</strong> e não substitui o acompanhamento de um profissional habilitado. Antes de começar uma atividade que possa afetar a sua saúde, consulte um profissional.</li>
        <li>Estimativas baseadas em pesquisas científicas descrevem médias de estudos, não garantias. Não prometemos nenhum resultado.</li>
      </ul>

      <h2>5. Uso permitido</h2>
      <p>Você concorda em não:</p>
      <ul>
        <li>usar o serviço para fins ilegais ou para guardar conteúdo ilegal, ofensivo ou que viole direitos de outras pessoas;</li>
        <li>incluir dados pessoais de outras pessoas sem autorização delas;</li>
        <li>tentar acessar contas ou dados de outras pessoas, contornar limites ou medidas de segurança, sobrecarregar o serviço ou usar meios automatizados sem a nossa autorização;</li>
        <li>copiar, revender ou explorar comercialmente o serviço.</li>
      </ul>
      <p>Se estas regras forem descumpridas, podemos suspender ou excluir a conta, sem prejuízo de outras medidas cabíveis.</p>

      <h2>6. Dados pessoais que tratamos</h2>
      <p>Tratamos os seus dados de acordo com a Lei Geral de Proteção de Dados Pessoais (Lei nº 13.709/2018, a “LGPD”). Somos os controladores dos dados descritos aqui. Coletamos apenas o necessário para o serviço funcionar:</p>
      <ul>
        <li><strong>Conta:</strong> nome ou apelido, e-mail, senha (guardada apenas em forma cifrada, que não permite recuperá-la), fuso horário e datas de criação e de confirmação do e-mail;</li>
        <li><strong>Uso do serviço:</strong> hábitos, metas e seu histórico, registros e anotações que você incluir;</li>
        <li><strong>Plano:</strong> plano atual e situação da assinatura simulada;</li>
        <li><strong>Aceite:</strong> versão destes termos que você aceitou e a data do aceite;</li>
        <li><strong>Segurança:</strong> códigos de confirmação e de redefinição de senha e informações da sessão de acesso.</li>
      </ul>
      <p><strong>Evite incluir dados sensíveis</strong>, como informações detalhadas sobre a sua saúde, nos nomes de hábitos e nas anotações. O serviço não precisa deles para funcionar. Se você os incluir por vontade própria, eles serão tratados apenas para exibir as suas informações a você e serão protegidos como os demais dados.</p>

      <h2>7. Para que usamos os seus dados</h2>
      <ul>
        <li>Para criar e manter a sua conta e oferecer o serviço que você pediu (execução de contrato, art. 7º, V, da LGPD);</li>
        <li>para enviar e-mails necessários, como confirmação de e-mail, redefinição de senha, avisos sobre a sua conta e sobre mudanças nestes termos;</li>
        <li>para proteger o serviço e as contas contra fraudes e acessos indevidos (legítimo interesse, art. 7º, IX);</li>
        <li>para cumprir obrigações legais e nos defender em processos (art. 7º, II e VI).</li>
      </ul>
      <p><strong>Não vendemos os seus dados</strong>, não os usamos para publicidade e não usamos ferramentas de análise de comportamento ou rastreamento de terceiros. O site usa apenas um cookie essencial para manter a sua sessão de acesso.</p>

      <h2>8. Com quem compartilhamos</h2>
      <p>Compartilhamos dados apenas com fornecedores que nos ajudam a operar o serviço, que os tratam em nosso nome e segundo as nossas instruções:</p>
      <ul>
        <li><strong>Amazon Web Services (AWS):</strong> hospedagem do serviço e do banco de dados, em servidores localizados nos <strong>Estados Unidos</strong>;</li>
        <li><strong>Brevo:</strong> envio de e-mails, que recebe o seu e-mail e o conteúdo das mensagens enviadas.</li>
      </ul>
      <p>Por isso, os seus dados são transferidos para fora do Brasil. Essa transferência é feita para executar o serviço que você contratou e com fornecedores que adotam medidas de segurança compatíveis com a LGPD (art. 33). Também podemos compartilhar dados quando a lei ou uma ordem de autoridade competente exigir.</p>

      <h2>9. Seus direitos</h2>
      <p>A LGPD garante a você, entre outros, os direitos de confirmar se tratamos os seus dados, acessá-los, corrigi-los, pedir a portabilidade, saber com quem os compartilhamos, pedir a eliminação e revogar o consentimento quando ele for a base do tratamento (art. 18). Para exercê-los:</p>
      <ul>
        <li><strong>Baixar os seus dados:</strong> na tela Mais, peça a cópia dos seus dados em CSV;</li>
        <li><strong>Corrigir:</strong> altere nome, hábitos, metas e registros pelo próprio serviço;</li>
        <li><strong>Excluir tudo:</strong> na tela Mais, exclua a sua conta. Isso remove a conta e todos os dados ligados a ela;</li>
        <li><strong>Qualquer outro pedido:</strong> escreva para <a href="mailto:atendimento@apppequenospassos.com.br">atendimento@apppequenospassos.com.br</a> a partir do e-mail cadastrado. Responderemos em até 15 dias.</li>
      </ul>
      <p>Você também pode apresentar reclamação à Autoridade Nacional de Proteção de Dados (ANPD).</p>

      <h2>10. Por quanto tempo guardamos</h2>
      <ul>
        <li>Guardamos os seus dados enquanto a sua conta existir, ressalvado o item 2: na fase de testes, eles podem ser apagados antes.</li>
        <li>Quando a sua assinatura premium termina, os hábitos que você não escolher manter deixam de aparecer, ficam guardados por 3 meses para o caso de você assinar novamente e então são removidos, com aviso prévio.</li>
        <li>Ao excluir a conta, os dados são removidos do serviço imediatamente. Cópias de segurança são apagadas automaticamente em até 14 dias.</li>
        <li>Podemos manter dados pelo prazo exigido por lei ou necessário para nos defender em processos.</li>
      </ul>

      <h2>11. Segurança</h2>
      <p>Usamos conexão cifrada (HTTPS), guardamos senhas apenas em forma cifrada e limitamos o acesso aos dados. Nenhum sistema é totalmente seguro: se ocorrer um incidente de segurança que possa causar risco ou dano relevante a você, avisaremos você e a ANPD, como determina a LGPD.</p>

      <h2>12. Propriedade intelectual</h2>
      <p>O serviço, a marca, o visual e os conteúdos do Pequenos Passos são nossos ou de quem nos licenciou. O que você registra continua sendo seu; você nos autoriza a guardar e exibir esse conteúdo apenas para oferecer o serviço a você.</p>

      <h2>13. Responsabilidade</h2>
      <ul>
        <li>Na máxima extensão permitida pela lei, não nos responsabilizamos por: perda de dados, em especial na fase de testes; indisponibilidade ou erros do serviço; decisões que você tomar com base no serviço; resultados não alcançados; ou danos causados por terceiros, pelo uso indevido da sua conta ou por falhas de serviços que não controlamos, como a sua conexão ou o seu aparelho.</li>
        <li>Nada nestes termos afasta direitos que a lei garante a você e que não podem ser renunciados, inclusive os do Código de Defesa do Consumidor.</li>
      </ul>

      <h2>14. Encerramento</h2>
      <p>Você pode excluir a sua conta quando quiser. Podemos suspender ou encerrar contas que descumpram estes termos e encerrar o serviço, inclusive a fase de testes, a qualquer momento.</p>

      <h2>15. Mudanças nestes termos</h2>
      <p>Podemos atualizar estes termos. <strong>Quando isso acontecer, enviaremos um e-mail para o endereço cadastrado na sua conta</strong>, explicando o que mudou, antes de as mudanças entrarem em vigor, salvo quando a mudança for exigida por lei ou por segurança. Cada versão traz a sua data no início deste documento. Se não concordar com a nova versão, você pode excluir a sua conta; continuar usando o serviço depois da entrada em vigor significa que você concorda com ela.</p>

      <h2>16. Lei aplicável</h2>
      <p>Estes termos seguem as leis brasileiras. Eventuais disputas serão resolvidas no foro do seu domicílio, como prevê o Código de Defesa do Consumidor.</p>

      <h2>17. Contato</h2>
      <p>Encarregado pelo tratamento de dados pessoais: Hartur Barreto Brito, pelo e-mail <a href="mailto:atendimento@apppequenospassos.com.br">atendimento@apppequenospassos.com.br</a>.</p>
    </article>
  );
}
