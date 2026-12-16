<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { api } from '@/api';
import { errorMessage } from '@/api/client';
import type { ClassMilestone, Classroom } from '@/api/types';
import { useModal } from '@/composables/useModal';

/**
 * Add / edit a class (openspec capability serverless-classes-page): name and dates of the three milestones. The rules
 * of the dates are checked by the backend. Editing warns when a date changes, because the grades are recalculated.
 */
const emit = defineEmits<{ saved: [] }>();

const { element, show, hide } = useModal();
const { t } = useI18n();
const id = ref<number | null>(null);
const name = ref('');
const milestones = ref<{ number: number; start: string; end: string }[]>([]);
const original = ref('');
// computed on render, so it follows a change of language
const error = ref<(() => string) | null>(null);
const saving = ref(false);

const datesChanged = computed(() => id.value !== null && JSON.stringify(milestones.value) !== original.value);

function open(classroom?: Classroom) {
  id.value = classroom?.id ?? null;
  name.value = classroom?.name ?? '';
  milestones.value = [1, 2, 3].map((number) => {
    const m = classroom?.milestones.find((x) => x.number === number);
    return { number, start: m?.start ?? '', end: m?.end ?? '' };
  });
  original.value = JSON.stringify(milestones.value);
  error.value = null;
  saving.value = false;
  show();
}

async function save() {
  error.value = null;
  saving.value = true;
  const dates: ClassMilestone[] = milestones.value.map((m) => ({ number: m.number, start: m.start || null, end: m.end || null }));
  try {
    if (id.value === null) await api.createClass(name.value.trim(), dates);
    else await api.updateClass(id.value, name.value.trim(), dates);
    hide();
    emit('saved');
  } catch (e) {
    error.value = () => errorMessage(e, t('classForm.saveError'));
  } finally {
    saving.value = false;
  }
}

defineExpose({ open });
</script>

<template>
  <div ref="element" class="modal fade" id="classModal" tabindex="-1" aria-labelledby="classModalLabel" aria-hidden="true">
    <form id="class-form" novalidate @submit.prevent="save">
      <div class="modal-dialog">
        <div class="modal-content">
          <div class="modal-header">
            <h1 class="modal-title fs-5" id="classModalLabel">{{ t(id === null ? 'classForm.addTitle' : 'classForm.editTitle') }}</h1>
            <button type="button" class="btn-close" data-bs-dismiss="modal" :aria-label="t('common.close')"></button>
          </div>
          <div class="modal-body">
            <div class="mb-3">
              <label for="class-name" class="form-label">{{ t('common.name') }}</label>
              <input type="text" class="form-control" id="class-name" maxlength="255" placeholder="2027-1" required v-model="name">
            </div>
            <fieldset v-for="m in milestones" :key="m.number" class="mb-3">
              <legend class="fs-6 mb-1">{{ t('period.milestone', { n: m.number }) }}</legend>
              <div class="row g-2">
                <div class="col-6">
                  <label :for="`m${m.number}-start`" class="form-label small mb-1">{{ t('classForm.start') }}</label>
                  <input type="date" class="form-control" :id="`m${m.number}-start`" v-model="m.start">
                </div>
                <div class="col-6">
                  <label :for="`m${m.number}-end`" class="form-label small mb-1">{{ t('classForm.end') }}</label>
                  <input type="date" class="form-control" :id="`m${m.number}-end`" v-model="m.end">
                </div>
              </div>
            </fieldset>
            <div v-show="datesChanged" id="dates-change-warning" class="alert alert-warning small" role="status">
              {{ t('classForm.datesChanged') }}
            </div>
            <div v-if="error" id="class-form-error" class="alert alert-danger mb-0 small" role="alert">{{ error() }}</div>
          </div>
          <div class="modal-footer">
            <button type="submit" class="btn btn-primary" id="save-class" :disabled="saving">{{ t('common.save') }}</button>
          </div>
        </div>
      </div>
    </form>
  </div>
</template>
