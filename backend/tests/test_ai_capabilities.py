from __future__ import annotations

import json
import sys
import unittest
from unittest.mock import patch

from fastapi.responses import JSONResponse

from backend import ai_capabilities
from backend.routers import faces, system


class AICapabilityTests(unittest.IsolatedAsyncioTestCase):
    def test_frozen_build_disables_ai(self) -> None:
        with patch.object(sys, "frozen", True, create=True):
            self.assertFalse(ai_capabilities.detect_ai_face_enabled())

    async def test_disabled_face_routes_are_present_and_graceful(self) -> None:
        original = ai_capabilities.AI_FACE_ENABLED
        ai_capabilities.AI_FACE_ENABLED = False
        try:
            capability = await system.capabilities(None)
            self.assertFalse(capability.face_recognition)

            scan = await faces.start_face_scan(None, None, None)
            self.assertIsInstance(scan, JSONResponse)
            self.assertEqual(scan.status_code, 400)
            self.assertEqual(
                json.loads(scan.body)["msg"],
                ai_capabilities.AI_FACE_DISABLED_MESSAGE,
            )
            for response in (
                await faces.cluster_faces(None, None, None),
                await faces.update_face_cluster(
                    12,
                    None,
                    None,
                    None,
                ),
                await faces.merge_face_clusters(
                    None,
                    None,
                    None,
                ),
                await faces.detach_faces_from_cluster(
                    12,
                    None,
                    None,
                    None,
                ),
            ):
                self.assertIsInstance(response, JSONResponse)
                self.assertEqual(response.status_code, 400)

            clusters = await faces.list_face_clusters(
                False,
                None,
                None,
                None,
            )
            self.assertEqual(clusters, [])

            media = await faces.list_face_cluster_media(
                12,
                1,
                50,
                None,
                None,
            )
            self.assertEqual(media["items"], [])
            self.assertEqual(media["total"], 0)
        finally:
            ai_capabilities.AI_FACE_ENABLED = original

    def test_source_build_detects_installed_runtime(self) -> None:
        self.assertIsInstance(ai_capabilities.AI_FACE_ENABLED, bool)


if __name__ == "__main__":
    unittest.main()
