---
name: commit-changes
description: "Organize intended working tree changes into coherent Git commits and create them."
---

# Criar commits com separação lógica

Ao ser invocada, organize as alterações pretendidas no repositório atual em commits coerentes e crie esses commits sem pedir confirmação adicional.

1. Inspecione `git status`, a branch, os últimos commits e o diff completo, incluindo arquivos não rastreados. Leia os `AGENTS.md` aplicáveis e siga as convenções de mensagem já usadas no repositório.
2. Agrupe alterações que entregam a mesma mudança. Separe funcionalidades, documentação ou áreas independentes em commits diferentes. Não divida uma mudança relacionada só para aumentar a quantidade de commits.
3. Preserve alterações alheias ao pedido e arquivos não rastreados que não façam parte dos grupos pretendidos. Não descarte nem sobrescreva trabalho existente. Se não der para distinguir com segurança o que pertence à tarefa, deixe essa parte sem commit e explique no resumo.
4. Para cada grupo, faça stage apenas dos caminhos ou hunks correspondentes, revise o diff staged e crie uma mensagem curta que descreva a mudança. Nunca inclua segredos. Não faça amend, rebase, push ou outras operações fora da criação dos commits.
5. Não execute testes, a menos que o usuário peça. Rode `git diff --check` quando houver alterações staged. Ao terminar, confira os commits criados e `git status`; informe os hashes, grupos e qualquer alteração deixada pendente.

Se a árvore estiver limpa, informe que não há alterações para commit.
