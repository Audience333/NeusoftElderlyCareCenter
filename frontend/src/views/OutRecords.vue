<template>
  <component :is="isAdmin ? AdminOutRecords : WorkerOutward" />
</template>

<script setup>
import { computed } from 'vue'
import { useStore } from 'vuex'
import AdminOutRecords from './admin/AdminOutRecords.vue'
import WorkerOutward from './worker/WorkerOutward.vue'

const store = useStore()
const isAdmin = computed(() => store.getters.isAdmin)
</script>
