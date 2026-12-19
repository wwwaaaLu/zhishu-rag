import MarkdownIt from 'markdown-it'
import hljs from 'highlight.js/lib/core'
import java from 'highlight.js/lib/languages/java'
import js from 'highlight.js/lib/languages/javascript'
import ts from 'highlight.js/lib/languages/typescript'
import python from 'highlight.js/lib/languages/python'
import sql from 'highlight.js/lib/languages/sql'
import bash from 'highlight.js/lib/languages/bash'
import json from 'highlight.js/lib/languages/json'
import xml from 'highlight.js/lib/languages/xml'
import css from 'highlight.js/lib/languages/css'
import yaml from 'highlight.js/lib/languages/yaml'

for (const [name, language] of Object.entries({ java, javascript: js, typescript: ts, python, sql, bash, json, xml, css, yaml })) {
  hljs.registerLanguage(name, language)
}

const md = new MarkdownIt({ html: false, breaks: true, linkify: false })
md.disable('image')
md.validateLink = url => /^https?:\/\//i.test(url)
md.renderer.rules.link_open = (tokens, index, options, _env, renderer) => {
  tokens[index].attrSet('target', '_blank')
  tokens[index].attrSet('rel', 'noopener noreferrer')
  return renderer.renderToken(tokens, index, options)
}
md.renderer.rules.table_open = () => '<div class="table-scroll"><table>'
md.renderer.rules.table_close = () => '</table></div>'
md.renderer.rules.code_block = md.renderer.rules.fence = (tokens, index) => {
  const token = tokens[index]
  const lang = token.info.trim().split(/\s/)[0].toLowerCase()
  const escape = md.utils.escapeHtml
  let code = escape(token.content)
  if (lang && hljs.getLanguage(lang) && token.content.length < 50000) {
    code = hljs.highlight(token.content, { language: lang, ignoreIllegals: true }).value
  }
  return '<div class="snippet"><div><span>' + escape(lang || 'text') +
    '</span><button type="button" data-copy>复制代码</button></div><pre><code class="hljs">' +
    code + '</code></pre></div>'
}

export function renderMarkdown(source: string) {
  return md.render(source)
}
