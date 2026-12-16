import { shallowRef } from 'vue';
import { api } from '@/api';
import type { AppConfig } from '@/api/types';

/**
 * GET /api/config?groupId=, read once per group and page load (the milestones are those of the class of the group; the
 * periods depend on the day, a reload refreshes them).
 */
const loaded = new Map<number, Promise<AppConfig>>();

/** Forgets every configuration: a class or the class of a group changed. */
export function clearConfig() {
  loaded.clear();
}

export function useConfig(groupId: number) {
  const config = shallowRef<AppConfig | null>(null);

  async function load(): Promise<AppConfig> {
    let pending = loaded.get(groupId);
    if (!pending) {
      pending = api.config(groupId);
      loaded.set(groupId, pending);
      pending.catch(() => loaded.delete(groupId));
    }
    config.value = await pending;
    return config.value;
  }
  return { config, load };
}
