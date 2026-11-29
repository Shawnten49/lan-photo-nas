import { reactive } from "vue";

export type ToastTone = "success" | "error" | "info";

export interface ToastMessage {
  id: number;
  title: string;
  message?: string;
  tone: ToastTone;
}

const state = reactive({
  items: [] as ToastMessage[],
});

let nextId = 1;

function dismiss(id: number): void {
  const index = state.items.findIndex((item) => item.id === id);
  if (index >= 0) state.items.splice(index, 1);
}

function show(
  title: string,
  tone: ToastTone = "info",
  message?: string,
): number {
  const id = nextId++;
  state.items.push({ id, title, message, tone });
  window.setTimeout(() => dismiss(id), 4_500);
  return id;
}

export function useToast() {
  return {
    state,
    show,
    dismiss,
    success: (title: string, message?: string) =>
      show(title, "success", message),
    error: (title: string, message?: string) =>
      show(title, "error", message),
    info: (title: string, message?: string) => show(title, "info", message),
  };
}

