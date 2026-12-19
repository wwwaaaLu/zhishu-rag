import type { Session } from './sessions'

function plain(text: string) {
  return text.replace(/([\\`*_{}[\]()#+.!|>~-])/g, '\\$1').replaceAll('<', '&lt;')
}

export function asMarkdown(session: Session) {
  const title = plain(session.title.replace(/\s+/g, ' '))
  const parts = ['# ' + title]
  for (const turn of session.turns) {
    parts.push('## 我', plain(turn.prompt), '## 知枢', turn.answer)
    if (turn.notice) parts.push('> ' + plain(turn.notice))
  }
  return parts.join('\n\n') + '\n'
}

export function downloadSession(session: Session) {
  const file = new Blob([asMarkdown(session)], { type: 'text/markdown;charset=utf-8' })
  const link = document.createElement('a')
  link.href = URL.createObjectURL(file)
  const name = Array.from(session.title.replace(/[<>:"/\\|?*\p{Cc}]/gu, '_')).slice(0, 64).join('')
  link.download = '知枢-' + name + '.md'
  try { link.click() }
  finally { setTimeout(() => URL.revokeObjectURL(link.href), 30000) }
}
