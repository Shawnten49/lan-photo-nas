import { apiClient } from "./client";
import type { AuthUser, FamilyUser } from "./types";

export async function listFamilyUsers(): Promise<FamilyUser[]> {
  const { data } = await apiClient.get<FamilyUser[]>("/api/auth/users");
  return data;
}

export async function createFamilyUser(payload: {
  username: string;
  display_name: string;
  password: string;
}): Promise<AuthUser> {
  const { data } = await apiClient.post<AuthUser>("/api/auth/users", payload);
  return data;
}

export async function resetFamilyPassword(
  userId: number,
  password: string,
): Promise<AuthUser> {
  const { data } = await apiClient.patch<AuthUser>(
    `/api/auth/users/${userId}/password`,
    { password },
  );
  return data;
}
