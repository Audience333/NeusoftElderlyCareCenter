<template>
  <component :is="isAdmin ? AdminCheckOut : WorkerBackdown" />
</template>

<script setup>
import { computed } from 'vue'
import { useStore } from 'vuex'
import AdminCheckOut from './admin/AdminCheckOut.vue'
import WorkerBackdown from './worker/WorkerBackdown.vue'

const store = useStore()
const isAdmin = computed(() => store.getters.isAdmin)
</script>
