import { apiClient } from "./client";
import type { ArchiveRule, ArchiveRuleCreate } from "./types";

export async function getArchiveRules(userId?: number): Promise<ArchiveRule[]> {
  const { data } = await apiClient.get<ArchiveRule[]>("/api/rules", {
    params: userId ? { user_id: userId } : undefined,
  });
  return data;
}

export async function createArchiveRule(
  payload: ArchiveRuleCreate,
): Promise<ArchiveRule> {
  const { data } = await apiClient.post<ArchiveRule>("/api/rules", payload);
  return data;
}
