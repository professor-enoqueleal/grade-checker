<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { api } from '@/api';
import { errorMessage } from '@/api/client';
import type { ClassMilestone, Classroom } from '@/api/types';
import AppBreadcrumb from '@/components/AppBreadcrumb.vue';
import ClassFormModal from '@/components/ClassFormModal.vue';
import ConfirmModal from '@/components/ConfirmModal.vue';
import { clearConfig } from '@/composables/useConfig';
import { formatDay } from '@/i18n/dates';

/**
 * "Manage classes" (openspec capability serverless-classes-page), administrators only: active classes with the dates of
 * their milestones (Edit, Archive) and archived classes (Restore). Archiving hides every group of the class.
 */
const { t } = useI18n();
const classes = ref<Classroom[] | null>(null);
// messages are computed on render, so they follow a change of language
const pageError = ref<(() => string) | null>(null);
const alert = ref<(() => string) | null>(null);
const form = ref<InstanceType<typeof ClassFormModal> | null>(null);
const confirmation = ref<InstanceType<typeof ConfirmModal> | null>(null);

const active = computed(() => (classes.value ?? []).filter((c) => !c.archivedOn));
const archived = computed(() => (classes.value ?? []).filter((c) => c.archivedOn));

function dates(m: ClassMilestone): string {
  return m.start && m.end ? t('period.range', { start: formatDay(m.start), end: formatDay(m.end) }) : t('period.notConfigured');
}

async function load() {
  classes.value = (await api.classes()).classes;
}

async function reload() {
  clearConfig();   // the dates of the milestones may have changed
  try {
    await load();
  } catch (e) {
    alert.value = () => errorMessage(e, t('classes.loadError'));
  }
}

async function change(action: 'archive' | 'restore', id: number) {
  alert.value = null;
  try {
    await (action === 'archive' ? api.archiveClass(id) : api.restoreClass(id));
    await reload();
  } catch (e) {
    alert.value = () => errorMessage(e, t(action === 'archive' ? 'classes.archiveError' : 'classes.restoreError'));
  }
}

async function archive(c: Classroom) {
  const confirmed = await confirmation.value?.ask({
    title: t('classes.confirmArchiveTitle', { name: c.name }),
    message: t('classes.confirmArchive', { n: c.groups }, c.groups),
    action: t('groups.archive'),
  });
  if (!confirmed) return;
  change('archive', c.id);
}

onMounted(async () => {
  try {
    await load();
  } catch (e) {
    pageError.value = () => errorMessage(e, t('classes.loadError'));
  }
});
</script>

<template>
  <main class="container">
    <AppBreadcrumb :items="[{ label: t('common.home'), to: '/home' }, { label: t('classes.title') }]" />

    <div v-if="pageError" class="alert alert-danger" role="alert" id="classes-page-error">{{ pageError() }}</div>

    <template v-else>
      <div class="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
        <h4 class="mb-0">{{ t('classes.title') }}</h4>
        <a href="#" id="add-class-link" @click.prevent="form?.open()">{{ t('classes.addClass') }}</a>
      </div>

      <div v-if="alert" id="classes-alert" class="alert alert-danger" role="alert">{{ alert() }}</div>

      <div v-if="classes === null" class="gc-loader" role="status" :aria-label="t('common.loading')"></div>
      <p v-else-if="active.length === 0" class="text-body-secondary" id="no-classes">{{ t('classes.empty') }}</p>
      <div v-else class="table-responsive">
        <table class="table table-sm table-hover align-middle" id="classes-table">
          <thead>
            <tr>
              <th scope="col">{{ t('common.name') }}</th>
              <th v-for="n in 3" :key="n" scope="col" class="d-none d-md-table-cell">{{ t('period.milestone', { n }) }}</th>
              <th scope="col">{{ t('classes.colGroups') }}</th>
              <th scope="col">{{ t('common.actions') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="c in active" :key="c.id" :data-class-id="c.id">
              <td>
                <span class="class-name">{{ c.name }}</span>
                <!-- phones: the columns of the milestones are hidden and the dates go below the name -->
                <div v-for="m in c.milestones" :key="m.number" class="milestone-inline d-md-none small text-body-secondary">
                  {{ t('classes.milestoneLine', { n: m.number, dates: dates(m) }) }}
                </div>
              </td>
              <td v-for="m in c.milestones" :key="m.number" class="milestone-cell d-none d-md-table-cell" :data-milestone="m.number">{{ dates(m) }}</td>
              <td class="class-groups">{{ c.groups }}</td>
              <td class="class-actions">
                <a href="#" class="edit-class-link" @click.prevent="form?.open(c)">{{ t('common.edit') }}</a>
                <a href="#" class="archive-class-link" @click.prevent="archive(c)">{{ t('groups.archive') }}</a>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <template v-if="archived.length > 0">
        <h5 class="mt-4" id="archived-classes-title">{{ t('classes.archivedTitle') }}</h5>
        <div class="table-responsive">
          <table class="table table-sm align-middle text-body-secondary" id="archived-classes-table">
            <thead>
              <tr>
                <th scope="col">{{ t('common.name') }}</th>
                <th scope="col">{{ t('classes.colGroups') }}</th>
                <th scope="col" class="d-none d-sm-table-cell">{{ t('classes.colArchivedOn') }}</th>
                <th scope="col">{{ t('common.actions') }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="c in archived" :key="c.id" :data-class-id="c.id">
                <td class="class-name">{{ c.name }}</td>
                <td class="class-groups">{{ c.groups }}</td>
                <td class="d-none d-sm-table-cell">{{ c.archivedOn }}</td>
                <td class="class-actions">
                  <a href="#" class="restore-class-link" @click.prevent="change('restore', c.id)">{{ t('groups.restore') }}</a>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </template>

      <ClassFormModal ref="form" @saved="reload" />
      <ConfirmModal ref="confirmation" />
    </template>
  </main>
</template>

<style scoped>
.class-actions a + a { margin-left: 1rem; }
.class-name { overflow-wrap: anywhere; }
</style>
