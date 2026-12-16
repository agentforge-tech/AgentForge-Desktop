<template>
  <span class="preview-file-type-icon" :class="`is-${category}`" :title="label">
    <svg class="preview-file-type-svg" viewBox="0 0 24 24" aria-hidden="true">
      <g v-if="category === 'folder'">
        <path class="preview-file-folder" d="M3.2 6.8h6.1l1.8 2.1h9.7v9.7H3.2z" />
        <path class="preview-file-folder-line" d="M3.2 10.2h17.6" />
      </g>
      <g v-else>
        <path class="preview-file-shape" d="M5 3h8l4 4v14H5z" />
        <path class="preview-file-fold" d="M13 3v4h4" />

        <path v-if="category === 'html'" class="preview-file-glyph" d="M8.2 10.3 6.6 12l1.6 1.7M13.8 10.3 15.4 12l-1.6 1.7M12 9.4l-2 5.2" />

        <path v-else-if="category === 'markdown'" class="preview-file-glyph" d="M7 10.5h8M7.6 17v-4.8M7.6 17l-1.6-1.7M7.6 17l1.6-1.7M11.2 12.2l2.3 3.2 2.3-3.2V17" />

        <g v-else-if="category === 'image'">
          <circle class="preview-file-dot" cx="8.4" cy="10.9" r="1.05" />
          <path class="preview-file-glyph" d="m6.7 17 3.1-3.4 2 2 1.2-1.2 2.2 2.6" />
        </g>

        <g v-else-if="category === 'pdf'">
          <path class="preview-file-glyph" d="M7 10.4h8M7 13.2h5.8M7 16h4.4" />
          <path class="preview-file-glyph preview-file-pdf-ribbon" d="M12.8 10.2h2.8v6.4l-1.4-1-1.4 1z" />
        </g>

        <g v-else-if="category === 'office'">
          <template v-if="officeKind === 'sheet'">
            <rect class="preview-file-glyph" x="6.8" y="9.8" width="8.4" height="6.4" rx=".8" />
            <path class="preview-file-glyph" d="M6.8 12.8h8.4M10.6 9.8v6.4" />
          </template>
          <g v-else-if="officeKind === 'slide'">
            <path class="preview-file-glyph" d="M7 16.4v-3.2M9.5 16.4v-5.4M12 16.4v-4.3M14.5 16.4v-2.3" />
          </g>
          <path v-else class="preview-file-glyph" d="M7 10h8M7 12.8h8M7 15.6h5.5" />
        </g>

        <path v-else-if="category === 'code'" class="preview-file-glyph" d="M9 9.6c-1.2 0-1.2 2.2-2.2 2.2 1 0 1 2.2 2.2 2.2M15 9.6c1.2 0 1.2 2.2 2.2 2.2-1 0-1 2.2-2.2 2.2" />

        <path v-else-if="category === 'text'" class="preview-file-glyph" d="M7 10h8M7 12.8h8M7 15.6h5.5" />

        <g v-else>
          <circle class="preview-file-dot" cx="8.2" cy="13.8" r=".8" />
          <circle class="preview-file-dot" cx="11" cy="13.8" r=".8" />
          <circle class="preview-file-dot" cx="13.8" cy="13.8" r=".8" />
        </g>
      </g>
    </svg>
  </span>
</template>

<script>
import { extensionOf, resolvePreviewKind } from '../../utils/previewKind'

const LABELS = {
  html: 'HTML',
  htm: 'HTML',
  md: 'Markdown',
  markdown: 'Markdown',
  js: 'JavaScript',
  mjs: 'JavaScript',
  ts: 'TypeScript',
  tsx: 'TypeScript',
  jsx: 'JavaScript',
  vue: 'Vue',
  json: 'JSON',
  yaml: 'YAML',
  yml: 'YAML',
  xml: 'XML',
  sh: 'Shell',
  sql: 'SQL',
  css: 'CSS',
  scss: 'SCSS',
  py: 'Python',
  go: 'Go',
  rs: 'Rust',
  txt: 'Text',
  log: 'Log',
  csv: 'CSV',
  png: 'PNG',
  jpg: 'JPG',
  jpeg: 'JPEG',
  gif: 'GIF',
  webp: 'WebP',
  bmp: 'BMP',
  svg: 'SVG',
  pdf: 'PDF',
  doc: 'Word',
  docx: 'Word',
  xls: 'Excel',
  xlsx: 'Excel',
  ppt: 'PowerPoint',
  pptx: 'PowerPoint'
}

export default {
  name: 'PreviewFileIcon',
  props: {
    artifact: { type: Object, required: true }
  },
  computed: {
    category() {
      return resolvePreviewKind(this.artifact)
    },
    fileType() {
      return extensionOf(this.artifact)
    },
    officeKind() {
      if (['xls', 'xlsx'].includes(this.fileType)) return 'sheet'
      if (['ppt', 'pptx'].includes(this.fileType)) return 'slide'
      return 'doc'
    },
    label() {
      if (this.category === 'folder') return '文件夹'
      const value = LABELS[this.fileType]
      if (value) return value
      return this.fileType ? this.fileType.toUpperCase() : '文件'
    }
  }
}
</script>

<style scoped>
.preview-file-type-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 30px;
  width: 30px;
  height: 32px;
  border: 1px solid #dfe6f1;
  border-radius: 7px;
  background: #f4f6fa;
  color: #667085;
  box-sizing: border-box;
}
.preview-file-type-svg {
  width: 23px;
  height: 24px;
  overflow: visible;
}
.preview-file-shape,
.preview-file-fold,
.preview-file-folder,
.preview-file-folder-line,
.preview-file-glyph {
  fill: none;
  stroke: currentColor;
  stroke-width: 1.25;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.preview-file-shape {
  fill: rgba(255, 255, 255, 0.5);
}
.preview-file-fold {
  stroke-width: 1.15;
}
.preview-file-folder-line {
  opacity: 0.55;
}
.preview-file-glyph {
  stroke-width: 1.2;
}
.preview-file-dot {
  fill: currentColor;
  stroke: none;
}
.preview-file-pdf-ribbon {
  stroke-width: 1.15;
}
.preview-file-type-icon.is-html {
  border-color: #f0d2b4;
  background: #fff5ea;
  color: #c46a1a;
}
.preview-file-type-icon.is-markdown {
  border-color: #d5deeb;
  background: #f4f7fb;
  color: #4a678c;
}
.preview-file-type-icon.is-image {
  border-color: #cfe1f7;
  background: #eef7ff;
  color: #3d7fc9;
}
.preview-file-type-icon.is-pdf {
  border-color: #f2cccc;
  background: #fff1f1;
  color: #c94a4a;
}
.preview-file-type-icon.is-office {
  border-color: #cbe5d8;
  background: #eef9f3;
  color: #2f855a;
}
.preview-file-type-icon.is-code {
  border-color: #d4daf6;
  background: #f1f3ff;
  color: #5566c4;
}
.preview-file-type-icon.is-text {
  border-color: #dde3ec;
  background: #f7f9fc;
  color: #667085;
}
.preview-file-type-icon.is-folder {
  border-color: #eed9b8;
  background: #fff8ec;
  color: #b8812e;
}
.preview-file-type-icon.is-unknown {
  border-color: #dfe6f1;
  background: #f4f6fa;
  color: #7c889b;
}
</style>
