"""Note sync: one row per client_id, and a later push brings a deleted note back."""
import unittest

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine

from app.api.v1.sync import _sync_note
from app.db.database import Base
from app.models.models import Note


class SyncNoteTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.engine = create_async_engine("sqlite+aiosqlite:///:memory:")
        async with self.engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)
        self.db = AsyncSession(self.engine)

    async def asyncTearDown(self):
        await self.db.close()
        await self.engine.dispose()

    async def push(self, operation, payload=None, user="user-1", client_id="note-1"):
        server_id = await _sync_note(self.db, user, client_id, operation, payload or {})
        await self.db.commit()
        return server_id

    async def rows(self, user="user-1"):
        return (await self.db.scalars(select(Note).where(Note.user_id == user))).all()

    async def test_second_create_updates_instead_of_duplicating(self):
        first = await self.push("create", {"encrypted_payload": "one"})
        second = await self.push("create", {"encrypted_payload": "two"})
        rows = await self.rows()
        self.assertEqual(first, second)
        self.assertEqual(1, len(rows))
        self.assertEqual("two", rows[0].encrypted_payload)

    async def test_update_after_delete_restores(self):
        await self.push("create", {"encrypted_payload": "one"})
        await self.push("delete")
        await self.push("update", {"encrypted_payload": "one"})
        (note,) = await self.rows()
        self.assertFalse(note.is_deleted)
        self.assertIsNone(note.deleted_at)

    async def test_create_after_delete_restores(self):
        await self.push("create", {"encrypted_payload": "one"})
        await self.push("delete")
        await self.push("create", {"encrypted_payload": "one"})
        (note,) = await self.rows()
        self.assertFalse(note.is_deleted)

    async def test_same_client_id_other_user_is_untouched(self):
        await self.push("create", {"encrypted_payload": "mine"})
        await self.push("create", {"encrypted_payload": "theirs"}, user="user-2")
        (mine,) = await self.rows()
        (theirs,) = await self.rows("user-2")
        self.assertEqual("mine", mine.encrypted_payload)
        self.assertEqual("theirs", theirs.encrypted_payload)

    async def test_delete_unknown_creates_nothing(self):
        await self.push("delete")
        self.assertEqual([], list(await self.rows()))

    async def test_partial_create_keeps_omitted_fields(self):
        await self.push("create", {"encrypted_payload": "one", "color": "#fff", "is_favorite": True, "notebook_id": "nb"})
        await self.push("create", {"encrypted_payload": "two"})
        (note,) = await self.rows()
        self.assertEqual("#fff", note.color)
        self.assertTrue(note.is_favorite)
        self.assertEqual("nb", note.notebook_id)


if __name__ == "__main__":
    unittest.main()
