import { apiClient } from "./client";
import type { LicenseStatus } from "./types";

export async function getLicenseStatus(): Promise<LicenseStatus> {
  const { data } = await apiClient.get<LicenseStatus>("/api/license/status");
  return data;
}

export async function activateLicense(
  licenseKey: string,
): Promise<LicenseStatus> {
  const { data } = await apiClient.post<LicenseStatus>(
    "/api/license/activate",
    { license_key: licenseKey.trim() },
  );
  return data;
}
