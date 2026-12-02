import { apiClient } from "./client";
import type { NetworkInfo, SystemCapabilities } from "./types";

export async function getNetworkInfo(): Promise<NetworkInfo> {
  const { data } = await apiClient.get<NetworkInfo>("/api/system/network_info");
  return data;
}

export async function getSystemCapabilities(): Promise<SystemCapabilities> {
  const { data } = await apiClient.get<SystemCapabilities>(
    "/api/system/capabilities",
  );
  return data;
}
