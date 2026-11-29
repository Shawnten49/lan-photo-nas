import { apiClient } from "./client";
import type { NetworkInfo } from "./types";

export async function getNetworkInfo(): Promise<NetworkInfo> {
  const { data } = await apiClient.get<NetworkInfo>("/api/system/network_info");
  return data;
}
