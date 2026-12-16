import { onBeforeUnmount, onMounted, ref } from 'vue';
import { Modal } from 'bootstrap';

/** Bootstrap modal bound to a template ref: show(), hide(), disposed with the component. */
export function useModal() {
  const element = ref<HTMLElement | null>(null);
  let modal: Modal | null = null;
  // Bootstrap ignores hide() during the opening animation: the request waits for the end of it
  let opening = false;
  let hideWhenShown = false;

  onMounted(() => {
    if (!element.value) return;
    modal = Modal.getOrCreateInstance(element.value);
    element.value.addEventListener('shown.bs.modal', () => {
      opening = false;
      if (hideWhenShown) modal?.hide();
    });
  });
  onBeforeUnmount(() => {
    modal?.dispose();
    modal = null;
    // a modal open while leaving the page leaves the backdrop and the body class behind
    document.querySelectorAll('.modal-backdrop').forEach((b) => b.remove());
    document.body.classList.remove('modal-open');
    document.body.style.removeProperty('overflow');
    document.body.style.removeProperty('padding-right');
  });

  return {
    element,
    show: () => {
      opening = true;
      hideWhenShown = false;
      modal?.show();
    },
    hide: () => {
      if (opening) hideWhenShown = true;
      else modal?.hide();
    },
  };
}
