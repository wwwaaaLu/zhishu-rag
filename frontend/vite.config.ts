import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'ZHISHU_')
  const target = env.ZHISHU_BACKEND || 'http://127.0.0.1:10010'
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(target)) {
    throw new Error('ZHISHU_BACKEND 应为本机 HTTP 地址和端口，不含 /api 或尾部斜线')
  }
  return {
    plugins: [vue()],
    server: {
      host: '127.0.0.1', port: 5173, strictPort: true,
      proxy: { '^/api/(chat|streamChat|answer|streamAnswer|insert|documents(?:/[0-9a-f-]+)?)$': { target, changeOrigin: true } },
    },
  }
})
