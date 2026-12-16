<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { api } from '@/api';
import { errorMessage } from '@/api/client';
import type { Classroom } from '@/api/types';
import { useModal } from '@/composables/useModal';

/**
 * Add / edit a group (openspec capability group-management). The backend validates the repository on GitHub and
 * stores it with the spelling of GitHub. The class gives the milestones; a new group starts in the newest active one.
 * Editing warns when the repository or the class changes.
 */
const props = defineProps<{ /** active classes, newest first; null while loading */ classes: Classroom[] | null }>();
const emit = defineEmits<{ saved: [] }>();

const { element, show, hide } = useModal();
const { t } = useI18n();
const id = ref<number | null>(null);
const name = ref('');
const repositoryUrl = ref('');
const originalUrl = ref('');
const classId = ref<number | null>(null);
const originalClassId = ref<number | null>(null);
// computed on render, so it follows a change of language
const error = ref<(() => string) | null>(null);
const saving = ref(false);

const repositoryChanged = computed(() => id.value !== null && repositoryUrl.value.trim() !== originalUrl.value);
const classChanged = computed(() => id.value !== null && classId.value !== originalClassId.value);

function open(group?: { id: number; name: string; repositoryUrl: string; classId: number }) {
  id.value = group?.id ?? null;
  name.value = group?.name ?? '';
  repositoryUrl.value = group?.repositoryUrl ?? '';
  originalUrl.value = group?.repositoryUrl ?? '';
  classId.value = group?.classId ?? props.classes?.[0]?.id ?? null;
  originalClassId.value = group?.classId ?? null;
  error.value = null;
  saving.value = false;
  show();
}

// the form may be opened before the classes arrive
watch(() => props.classes, (classes) => {
  classId.value ??= classes?.[0]?.id ?? null;
});

async function save() {
  error.value = null;
  const n = name.value.trim();
  const url = repositoryUrl.value.trim();
  if (!n || !url) {
    error.value = () => t('groupForm.required');
    return;
  }
  if (classId.value === null) return;   // no active class: the form says so and the button is disabled
  saving.value = true;
  try {
    if (id.value === null) await api.createGroup(n, url, classId.value);
    else await api.updateGroup(id.value, n, url, classId.value);
    hide();
    emit('saved');
  } catch (e) {
    error.value = () => errorMessage(e, t('groupForm.saveError'));
  } finally {
    saving.value = false;
  }
}

defineExpose({ open });
</script>

<template>
  <div ref="element" class="modal fade" id="groupModal" tabindex="-1" aria-labelledby="groupModalLabel" aria-hidden="true">
    <form id="group-form" novalidate @submit.prevent="save">
      <div class="modal-dialog">
        <div class="modal-content">
          <div class="modal-header">
            <h1 class="modal-title fs-5" id="groupModalLabel">{{ t(id === null ? 'groupForm.addTitle' : 'groupForm.editTitle') }}</h1>
            <button type="button" class="btn-close" data-bs-dismiss="modal" :aria-label="t('common.close')"></button>
          </div>
          <div class="modal-body">
            <div class="mb-3">
              <label for="group-name" class="form-label">{{ t('common.name') }}</label>
              <input type="text" class="form-control" id="group-name" maxlength="255" required v-model="name">
            </div>
            <div class="mb-3">
              <label for="repository-url" class="form-label">{{ t('groupForm.repositoryUrl') }}</label>
              <input type="url" class="form-control" id="repository-url" maxlength="255"
                     :placeholder="t('groupForm.repositoryPlaceholder')" required v-model="repositoryUrl">
            </div>
            <div class="mb-3">
              <label v-if="classes?.length !== 0" for="group-class" class="form-label">{{ t('groups.colClass') }}</label>
              <select v-if="classes?.length !== 0" class="form-select" id="group-class" v-model="classId">
                <option v-for="c in classes" :key="c.id" :value="c.id">{{ c.name }}</option>
              </select>
              <div v-else class="alert alert-warning small mb-0" role="status" id="no-active-class">
                {{ t('groupForm.noClass') }} <RouterLink to="/classes">{{ t('classes.title') }}</RouterLink>
              </div>
            </div>
            <div v-show="classChanged" id="class-change-warning" class="alert alert-warning small" role="status">
              {{ t('groupForm.classChanged') }}
            </div>
            <div v-show="repositoryChanged" id="repository-change-warning" class="alert alert-warning small" role="status">
              {{ t('groupForm.repositoryChanged') }}
            </div>
            <div v-if="error" id="group-form-error" class="alert alert-danger mb-0 small" role="alert">{{ error() }}</div>
          </div>
          <div class="modal-footer">
            <button type="submit" class="btn btn-primary" id="save-group" :disabled="saving || !classes?.length">{{ t('common.save') }}</button>
          </div>
        </div>
      </div>
    </form>
  </div>
</template>
