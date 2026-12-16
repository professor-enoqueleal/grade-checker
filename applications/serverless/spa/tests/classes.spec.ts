import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils';

const api = vi.hoisted(() => ({
  classes: vi.fn(), createClass: vi.fn(), updateClass: vi.fn(), archiveClass: vi.fn(), restoreClass: vi.fn(),
  groups: vi.fn(), archivedGroups: vi.fn(), config: vi.fn(), createGroup: vi.fn(), gradebook: vi.fn(), groupGrades: vi.fn(),
}));
const push = vi.hoisted(() => vi.fn());
const query = vi.hoisted(() => ({ value: {} as Record<string, string> }));
vi.mock('@/api', () => ({ api }));
vi.mock('vue-router', () => ({ useRouter: () => ({ push }), useRoute: () => ({ query: query.value }) }));
vi.mock('@/composables/useModal', async () => {
  const { ref } = await import('vue');
  return { useModal: () => ({ element: ref(null), show: vi.fn(), hide: vi.fn() }) };
});

import ClassesView from '@/views/ClassesView.vue';
import GradesView from '@/views/GradesView.vue';
import GroupsView from '@/views/GroupsView.vue';
import HomeView from '@/views/HomeView.vue';
import GradingExplanation from '@/components/GradingExplanation.vue';
import GroupFormModal from '@/components/GroupFormModal.vue';
import { ApiError } from '@/api/client';
import { apiErrorText } from '@/i18n/apiErrors';
import { i18n } from '@/i18n';
import { clearConfig, useConfig } from '@/composables/useConfig';
import { config as mockConfig, currentClass } from '../mock/data';

const none = { start: null, end: null };
const active = { id: 2, name: '2027-1', groups: 2, archivedOn: null, milestones: [
  { number: 1, start: '2027-02-10', end: '2027-03-31' }, { number: 2, ...none }, { number: 3, ...none }] };
const archived = { ...active, id: 1, name: '2026-2', groups: 1, archivedOn: 'Dec 15, 2026' };
const global = { stubs: { RouterLink: RouterLinkStub } };

beforeEach(() => {
  vi.clearAllMocks();
  query.value = {};
  api.classes.mockResolvedValue({ classes: [active, archived] });
});
afterEach(() => {
  i18n.global.locale.value = 'en';
  vi.restoreAllMocks();
});

describe('classes page (openspec capability serverless-classes-page)', () => {
  async function page() {
    const w = mount(ClassesView, { global });
    await flushPromises();
    return w;
  }

  it('active classes with dates and archived ones apart', async () => {
    const w = await page();
    expect(w.findAll('#classes-table .milestone-cell').map((c) => c.text()))
      .toEqual(['Feb 10, 2027 – Mar 31, 2027', 'Not configured', 'Not configured']);
    expect(w.find('#archived-classes-table').text()).toContain('2026-2');
    expect(w.find('#archived-classes-table').text()).toContain('Dec 15, 2026');
  });

  it('no active class', async () => {
    api.classes.mockResolvedValue({ classes: [archived] });
    expect((await page()).find('#no-classes').text()).toBe('No active classes.');
  });

  it('archive asks first, with the number of groups; restore does not ask', async () => {
    const w = await page();
    await w.find('.archive-class-link').trigger('click');
    expect(w.find('#confirmModalLabel').text()).toBe('Archive 2027-1?');
    expect(w.find('#confirm-message').text()).toContain('2 groups of the class disappear');
    expect(w.find('#confirm-action').text()).toBe('Archive');
    // Cancel, Esc, the X and a click outside all end in this event of Bootstrap
    w.find('#confirmModal').element.dispatchEvent(new Event('hidden.bs.modal'));
    await flushPromises();
    expect(api.archiveClass).not.toHaveBeenCalled();
    // the previous question is over: its button does nothing
    await w.find('#confirm-action').trigger('click');
    await flushPromises();
    expect(api.archiveClass).not.toHaveBeenCalled();

    await w.find('.archive-class-link').trigger('click');
    await w.find('#confirm-action').trigger('click');
    await flushPromises();
    expect(api.archiveClass).toHaveBeenCalledWith(2);
    await w.find('.restore-class-link').trigger('click');
    expect(api.restoreClass).toHaveBeenCalledWith(1);
  });

  it('the form warns about new dates, sends empty dates as null and shows the error in Portuguese', async () => {
    const w = await page();
    await w.find('.edit-class-link').trigger('click');
    const warning = () => (w.find('#dates-change-warning').element as HTMLElement).style.display;
    expect(warning()).toBe('none');
    await w.find('#m1-end').setValue('2027-04-07');
    expect(warning()).toBe('');

    i18n.global.locale.value = 'pt-BR';
    api.updateClass.mockRejectedValueOnce(new ApiError(400, 'bad_request', 'Milestone 2 must start after the end of the previous milestone.'));
    await w.find('#class-form').trigger('submit');
    await flushPromises();
    expect(api.updateClass).toHaveBeenCalledWith(2, '2027-1',
      [{ number: 1, start: '2027-02-10', end: '2027-04-07' }, { number: 2, ...none }, { number: 3, ...none }]);
    expect(w.find('#class-form-error').text()).toBe('O marco 2 precisa começar depois do fim do marco anterior.');
  });
});

describe('classes in the other pages', () => {
  it('every message with the number of a milestone is translated', () => {
    i18n.global.locale.value = 'pt-BR';
    for (const m of ['Milestone 1: enter both dates or none.', 'Milestone 2: invalid date.', 'Milestone 3: the start date must not be after the end date.']) {
      expect(apiErrorText('bad_request', m)).toMatch(/^Marco \d: /);
    }
  });

  it('home: groups under their class, newest class first', async () => {
    const g = (id: number, classId: number, className: string) => ({ id, name: `g${id}`, repositoryUrl: '', owner: 'o', repository: 'r', members: 0, classId, className });
    api.groups.mockResolvedValue([g(1, 1, '2026-2'), g(2, 2, '2027-1'), g(3, 1, '2026-2')]);
    const w = mount(HomeView, { global });
    await flushPromises();
    expect(w.findAll('.class-title').map((h) => h.text())).toEqual(['2027-1', '2026-2']);
  });

  it('groups page: a student reads the message about groups, whichever request is refused first', async () => {
    api.groups.mockResolvedValue([]);
    api.archivedGroups.mockRejectedValue(new ApiError(403, 'FORBIDDEN', 'Only administrators can manage groups.'));
    api.classes.mockRejectedValue(new ApiError(403, 'FORBIDDEN', 'Only administrators can manage classes.'));
    const w = mount(GroupsView, { global });
    await flushPromises();
    expect(w.find('#groups-page-error').text()).toBe('Only administrators can manage groups.');
  });

  it('group form: newest active class preselected; without classes it cannot save', async () => {
    const form = mount(GroupFormModal, { props: { classes: [active] }, global });
    (form.vm as unknown as { open(): void }).open();
    await form.vm.$nextTick();
    expect((form.find('#group-class').element as HTMLSelectElement).selectedOptions[0].text).toBe('2027-1');
    await form.find('#group-name').setValue('n');
    await form.find('#repository-url').setValue('https://github.com/o/r');
    await form.find('form').trigger('submit');
    expect(api.createGroup).toHaveBeenCalledWith('n', 'https://github.com/o/r', 2);

    const empty = mount(GroupFormModal, { props: { classes: [] }, global });
    expect(empty.find('#no-active-class').text()).toContain('Create a class first.');
    expect(empty.find('#save-group').attributes('disabled')).toBeDefined();
  });

  it('group form opened before the classes arrive: selects the newest one when they do', async () => {
    const form = mount(GroupFormModal, { props: { classes: null as null | typeof active[] }, global });
    (form.vm as unknown as { open(): void }).open();
    await form.vm.$nextTick();
    expect(form.find('#no-active-class').exists()).toBe(false);
    expect(form.find('#save-group').attributes('disabled')).toBeDefined();
    await form.setProps({ classes: [active] });
    expect((form.find('#group-class').element as HTMLSelectElement).selectedOptions[0].text).toBe('2027-1');
    expect(form.find('#save-group').attributes('disabled')).toBeUndefined();
  });

  it('grades: the newest active class by default; an archived one has no links to its groups', async () => {
    const book = (c: typeof active | typeof archived) => ({ class: { id: c.id, name: c.name, archived: !!c.archivedOn }, groups: [{ id: 7, name: 'amis', students: ['ana'] }] });
    api.groupGrades.mockResolvedValue({ groupId: 7, students: [{ login: 'ana', m1: 1, m2: null, m3: null, total: 1 }], provisionalMilestones: [], excludedCommits: 0 });
    api.gradebook.mockResolvedValue(book(active));
    let w = mount(GradesView, { global });
    await flushPromises();
    expect(api.gradebook).toHaveBeenCalledWith(2);
    expect(w.findAll('#grades-class option').map((o) => o.text())).toEqual(['2027-1', '2026-2 (archived)']);
    expect(w.find('#grades-tbody').findComponent(RouterLinkStub).exists()).toBe(true);
    await w.find('#grades-class').setValue(1);
    expect(push).toHaveBeenCalledWith({ name: 'grades', query: { class: '1' } });

    query.value = { class: '1' };
    api.gradebook.mockResolvedValue(book(archived));
    w = mount(GradesView, { global });
    await flushPromises();
    expect(api.gradebook).toHaveBeenLastCalledWith(1);
    expect(w.find('#grades-tbody').text()).toContain('amis');
    expect(w.find('#grades-tbody').findComponent(RouterLinkStub).exists()).toBe(false);
  });

  it('configuration read once per group, and again after a class changes', async () => {
    api.config.mockResolvedValue({});
    await useConfig(1).load();
    await useConfig(1).load();
    await useConfig(2).load();
    expect(api.config.mock.calls).toEqual([[1], [2]]);
    clearConfig();
    await useConfig(1).load();
    expect(api.config).toHaveBeenCalledTimes(3);
  });

  it('the explanation accepts a milestone without dates', () => {
    const explanation = structuredClone(mockConfig(currentClass()).gradingExplanation);
    Object.assign(explanation.milestones[2], none);
    const w = mount(GradingExplanation, { props: { gx: explanation }, global });
    expect(w.text()).toContain('Milestone 3: not configured');
  });
});
