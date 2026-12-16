<template>
  <div class="preview-viewer" :style="{ zoom: scale / 100 }">
    <HtmlPreview v-if="kind === 'html'" :artifact="artifact" />
    <MarkdownPreview v-else-if="kind === 'markdown'" :artifact="artifact" />
    <ImagePreview v-else-if="kind === 'image'" :artifact="artifact" />
    <PdfPreview v-else-if="kind === 'pdf'" :artifact="artifact" />
    <CodePreview v-else-if="kind === 'code' || kind === 'text'" :artifact="artifact" />
    <UnsupportedPreview v-else :artifact="artifact" @system-open="$emit('system-open', $event)" />
  </div>
</template>

<script>
import HtmlPreview from './viewers/HtmlPreview.vue'
import MarkdownPreview from './viewers/MarkdownPreview.vue'
import ImagePreview from './viewers/ImagePreview.vue'
import PdfPreview from './viewers/PdfPreview.vue'
import CodePreview from './viewers/CodePreview.vue'
import UnsupportedPreview from './viewers/UnsupportedPreview.vue'
import { resolvePreviewKind } from '../../utils/previewKind'

export default {
  name: 'PreviewViewer',
  components: { HtmlPreview, MarkdownPreview, ImagePreview, PdfPreview, CodePreview, UnsupportedPreview },
  props: {
    artifact: { type: Object, required: true },
    scale: { type: Number, default: 100 }
  },
  computed: {
    kind() {
      return resolvePreviewKind(this.artifact)
    }
  }
}
</script>

<style scoped>
.preview-viewer {
  display: flex;
  width: 100%;
  height: 100%;
  min-height: 0;
  align-items: stretch;
  justify-content: stretch;
  overflow: auto;
  background: #fff;
}
</style>
