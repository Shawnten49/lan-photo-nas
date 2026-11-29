import { apiClient } from "./client";
import type { DiskCandidate, RegisterDiskRequest, StorageDisk } from "./types";

export async function getDisks(): Promise<StorageDisk[]> {
  const { data } = await apiClient.get<StorageDisk[]>("/api/disks");
  return data;
}

export async function getDiskCandidates(): Promise<DiskCandidate[]> {
  const { data } = await apiClient.get<DiskCandidate[]>("/api/disks/candidates");
  return data;
}

export async function registerDisk(
  payload: RegisterDiskRequest,
): Promise<StorageDisk> {
  const { data } = await apiClient.post<StorageDisk>(
    "/api/disks/register",
    payload,
  );
  return data;
}

