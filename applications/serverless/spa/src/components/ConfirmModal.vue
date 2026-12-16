<script setup lang="ts">
import { ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { useModal } from '@/composables/useModal';

/**
 * Confirmation of an action (openspec capability serverless-spa-shell), instead of window.confirm: ask() resolves to
 * true only with the button of the action; Cancel, Esc, the X and a click outside resolve to false.
 */
interface Question { title: string; message: string; action: string }

const { element, show, hide } = useModal();
const { t } = useI18n();
const question = ref<Question>({ title: '', message: '', action: '' });
const cancelButton = ref<HTMLButtonElement | null>(null);
let answer: ((confirmed: boolean) => void) | null = null;
let origin: HTMLElement | null = null;

function ask(q: Question): Promise<boolean> {
  settle(false);
  question.value = q;
  origin = document.activeElement as HTMLElement | null;
  show();
  return new Promise((resolve) => { answer = resolve; });
}

function settle(confirmed: boolean) {
  answer?.(confirmed);
  answer = null;
}

function confirm() {
  settle(true);
  hide();
}

function hidden() {
  settle(false);
  // the link may be gone with its row; no scroll, because the page may be scrolling to an error
  if (origin?.isConnected) origin.focus({ preventScroll: true });
  origin = null;
}

defineExpose({ ask });
</script>

<template>
  <div ref="element" class="modal fade" id="confirmModal" tabindex="-1" aria-labelledby="confirmModalLabel" aria-describedby="confirm-message"
       aria-hidden="true" v-on="{ 'shown.bs.modal': () => cancelButton?.focus(), 'hidden.bs.modal': hidden }">
    <div class="modal-dialog modal-dialog-centered">
      <div class="modal-content">
        <div class="modal-header">
          <h1 class="modal-title fs-5" id="confirmModalLabel">{{ question.title }}</h1>
          <button type="button" class="btn-close" data-bs-dismiss="modal" :aria-label="t('common.close')"></button>
        </div>
        <div class="modal-body" id="confirm-message">{{ question.message }}</div>
        <div class="modal-footer">
          <button ref="cancelButton" type="button" class="btn btn-secondary" id="confirm-cancel" data-bs-dismiss="modal">{{ t('common.cancel') }}</button>
          <button type="button" class="btn btn-danger" id="confirm-action" @click="confirm">{{ question.action }}</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.modal-title, .modal-body { overflow-wrap: anywhere; }
.modal-title { min-width: 0; }
</style>
