<script setup>
import { ref, watch } from 'vue'

const props = defineProps({
  show: Boolean,
  title: { type: String, required: true },
  initialValue: { type: String, default: '' },
  placeholder: { type: String, default: '' }
})

const emit = defineEmits(['update:show', 'submit'])
const value = ref('')

watch(
  () => props.show,
  (visible) => {
    if (visible) value.value = props.initialValue
  },
  { immediate: true }
)

function close() {
  emit('update:show', false)
}

function submit() {
  emit('submit', value.value)
}
</script>

<template>
  <van-popup :show="show" position="bottom" round @update:show="emit('update:show', $event)">
    <section class="name-editor safe-area-bottom">
      <h2>{{ title }}</h2>
      <van-field v-model="value" :placeholder="placeholder" maxlength="30" clearable autofocus />
      <div class="name-editor-actions">
        <van-button plain type="default" @click="close">取消</van-button>
        <van-button type="primary" @click="submit">确定</van-button>
      </div>
    </section>
  </van-popup>
</template>

<style scoped>
.name-editor {
  padding: 20px 20px 0;
}

h2 {
  margin: 0 0 14px;
  font-size: 18px;
}

.name-editor-actions {
  display: flex;
  gap: 12px;
  margin-top: 18px;
}

.name-editor-actions .van-button {
  flex: 1;
}
</style>