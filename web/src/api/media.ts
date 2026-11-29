import { apiClient } from "./client";
import type {
  MediaFolderSummary,
  MediaStats,
  TimelineParams,
  TimelineResponse,
} from "./types";

export async function getMediaStats(userId?: number): Promise<MediaStats> {
  const { data } = await apiClient.get<MediaStats>("/api/media/stats", {
    params: userId ? { user_id: userId } : undefined,
  });
  return data;
}

export async function getMediaFolders(
  userId?: number,
): Promise<MediaFolderSummary[]> {
  const { data } = await apiClient.get<MediaFolderSummary[]>("/api/media/folders", {
    params: userId ? { user_id: userId } : undefined,
  });
  return data;
}

export async function getTimeline(
  params: TimelineParams,
): Promise<TimelineResponse> {
  const { data } = await apiClient.get<TimelineResponse>("/api/media/timeline", {
    params,
  });
  return data;
}

export async function getAllTimeline(
  params: Omit<TimelineParams, "page" | "page_size">,
  maxItems = 10_000,
): Promise<TimelineResponse["items"]> {
  const first = await getTimeline({
    ...params,
    page: 1,
    page_size: Math.min(200, maxItems),
  });
  const items = [...first.items];
  for (let page = 2; page <= first.total_pages && items.length < maxItems; page += 1) {
    const next = await getTimeline({
      ...params,
      page,
      page_size: 200,
    });
    items.push(...next.items);
    if (!next.items.length) break;
  }
  return items.slice(0, maxItems);
}

