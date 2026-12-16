<template>
  <div class="image-preview">
    <div v-if="error" class="preview-state">
      <i class="el-icon-picture-outline"></i>
      <p>图片加载失败，文件可能已被移动或删除。</p>
    </div>
    <img
      v-else
      :key="url"
      :src="url"
      :alt="artifact.name"
      class="image-preview-img"
      @error="error = true"
    />
  </div>
</template>

<script>
import { buildPreviewUrl } from '../../../utils/previewKind'

export default {
  name: 'ImagePreview',
  props: {
    artifact: { type: Object, required: true }
  },
  data() {
    return { error: false }
  },
  computed: {
    url() {
      return buildPreviewUrl(this.artifact.path)
    }
  },
  watch: {
    'artifact.path'() {
      this.error = false
    }
  }
}
</script>

<style scoped>
.image-preview {
  display: flex;
  width: 100%;
  height: 100%;
  align-items: center;
  justify-content: center;
  overflow: auto;
  background:
    linear-gradient(45deg, #f4f6f9 25%, transparent 25%),
    linear-gradient(-45deg, #f4f6f9 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, #f4f6f9 75%),
    linear-gradient(-45deg, transparent 75%, #f4f6f9 75%);
  background-position: 0 0, 0 8px, 8px -8px, -8px 0;
  background-size: 16px 16px;
}
.image-preview-img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
  box-shadow: 0 4px 18px rgba(23, 43, 77, 0.12);
}
.preview-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: #98a2b3;
  font-size: 13px;
}
.preview-state i {
  font-size: 28px;
  color: #b4c1d2;
}
</style>
