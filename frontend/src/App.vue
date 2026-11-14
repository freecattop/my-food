<script setup>
import { onMounted } from 'vue'
import { showFailToast } from 'vant'
import { useAppStore } from './stores/app'

const store = useAppStore()

onMounted(async () => {
  try {
    await store.refresh()
  } catch (error) {
    showFailToast(error.message || '数据加载失败')
  }
})
</script>

<template>
  <van-config-provider theme="light">
    <main class="app-shell">
      <van-loading v-if="!store.state.initialized" class="page-loading" vertical>正在准备菜谱本</van-loading>
      <router-view v-else />
    </main>
  </van-config-provider>
</template>