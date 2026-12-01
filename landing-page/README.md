# LanPhotoNAS Landing Page

独立的产品官网，使用 Vite、Vue 3、TypeScript 与 Tailwind CSS 构建。该工程与业务后台 `web/` 完全隔离，构建产物可直接部署到 Cloudflare Pages 或 Vercel。

## 本地开发

```bash
cd landing-page
npm install
npm run dev
```

生产构建：

```bash
npm run build
npm run preview
```

Vite 默认将静态产物输出到 `landing-page/dist/`。

## Cloudflare 受控下载

下载按钮不再使用公开对象存储直链。官网会调用同域 Pages Function 创建一次性
票据，再由 `dl.shawn99.top` 的 Cloudflare Worker 从私有 R2 返回安装包。

相关代码：

- `functions/api/download/start.ts`
- `src/composables/useDownloadGuard.ts`
- `../cloudflare/download-gateway/`

包含账号配置、D1 迁移、R2 上传、Pages 绑定和验证步骤的完整说明见
[`../cloudflare/README.md`](../cloudflare/README.md)。

## 替换产品截图

电脑端与手机端设备壳已拆分为 `src/components/ProductShells.vue`。向组件传入图片地址即可替换 CSS 占位界面：

```vue
<ProductShells
  laptop-image="/images/lanphotonas-desktop.webp"
  phone-image="/images/lanphotonas-mobile.webp"
/>
```

真实截图建议放在 `public/images/` 下，并使用 WebP 或 AVIF。电脑截图按 16:10 比例、手机截图按 9:18 比例准备，可获得最佳呈现效果。

## 上线前可替换项

- 在 `index.html` 中补充正式域名对应的 canonical 与 Open Graph 分享图。
- 在 `src/config/links.ts` 中统一替换 macOS、Windows、Android 下载直链、面包多购买地址与售后联系方式。
- 根据最终销售策略确认免费版额度、专业版权益与价格文案。
