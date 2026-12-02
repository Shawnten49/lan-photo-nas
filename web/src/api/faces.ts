import { apiClient } from "./client";
import type {
  FaceCluster,
  FaceClusterDetachResult,
  FaceClusterRunResult,
  FaceScanProgress,
  PersonMediaPage,
} from "./types";

export async function getFaceScanStatus(): Promise<FaceScanProgress> {
  const { data } = await apiClient.get<FaceScanProgress>(
    "/api/faces/scan/status",
  );
  return data;
}

export async function startFaceScan(): Promise<FaceScanProgress> {
  const { data } = await apiClient.post<FaceScanProgress>(
    "/api/faces/scan",
    {},
  );
  return data;
}

export async function startFaceClustering(): Promise<FaceClusterRunResult> {
  const { data } = await apiClient.post<FaceClusterRunResult>(
    "/api/faces/cluster",
    {},
    { timeout: 180_000 },
  );
  return data;
}

export async function getFaceClusters(
  includeHidden = false,
): Promise<FaceCluster[]> {
  const { data } = await apiClient.get<FaceCluster[]>(
    "/api/faces/clusters",
    { params: { include_hidden: includeHidden } },
  );
  return data;
}

export async function getFaceClusterMedia(
  clusterId: number,
  page = 1,
  pageSize = 80,
): Promise<PersonMediaPage> {
  const { data } = await apiClient.get<PersonMediaPage>(
    `/api/faces/clusters/${clusterId}/media`,
    {
      params: {
        page,
        page_size: pageSize,
      },
    },
  );
  return data;
}

export async function updateFaceCluster(
  clusterId: number,
  payload: {
    name?: string;
    cover_face_id?: number;
    is_hidden?: boolean;
  },
): Promise<FaceCluster> {
  const { data } = await apiClient.patch<FaceCluster>(
    `/api/faces/clusters/${clusterId}`,
    payload,
  );
  return data;
}

export async function mergeFaceClusters(
  sourceClusterIds: number[],
  targetClusterId: number,
): Promise<FaceCluster> {
  const { data } = await apiClient.post<FaceCluster>(
    "/api/faces/clusters/merge",
    {
      source_cluster_ids: sourceClusterIds,
      target_cluster_id: targetClusterId,
    },
  );
  return data;
}

export async function detachFaceClusterItems(
  clusterId: number,
  faceIds: number[],
  action: "new_cluster" | "ignore",
): Promise<FaceClusterDetachResult> {
  const { data } = await apiClient.post<FaceClusterDetachResult>(
    `/api/faces/clusters/${clusterId}/detach`,
    {
      face_ids: faceIds,
      action,
    },
  );
  return data;
}
