import { onBeforeUnmount, ref } from "vue";
import { getAdminJob, isTerminalJob } from "../api/admin";
import type { AdminJob } from "../api/types";

export function useJobPolling(intervalMs = 900) {
  const job = ref<AdminJob | null>(null);
  const polling = ref(false);
  let timer: number | null = null;
  let generation = 0;

  function stop(): void {
    generation += 1;
    polling.value = false;
    if (timer !== null) {
      window.clearTimeout(timer);
      timer = null;
    }
  }

  async function poll(jobId: string, onTerminal?: (job: AdminJob) => void) {
    const currentGeneration = ++generation;
    polling.value = true;
    const tick = async () => {
      if (currentGeneration !== generation) return;
      try {
        const next = await getAdminJob(jobId);
        if (currentGeneration !== generation) return;
        job.value = next;
        if (isTerminalJob(next.status)) {
          polling.value = false;
          onTerminal?.(next);
          return;
        }
        timer = window.setTimeout(tick, intervalMs);
      } catch {
        if (currentGeneration !== generation) return;
        timer = window.setTimeout(tick, Math.max(intervalMs, 1_500));
      }
    };
    await tick();
  }

  function reset(next: AdminJob | null = null): void {
    stop();
    job.value = next;
  }

  onBeforeUnmount(stop);

  return { job, polling, poll, stop, reset };
}

