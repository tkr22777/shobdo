from store.snapshot import INDEXES_SCRIPT, SnapshotStore


def test_restore_creates_the_indexes_after_restoring(tmp_path, monkeypatch):
    (tmp_path / "snap").mkdir()
    (tmp_path / "snap" / "Dictionary.gz").write_bytes(b"x")
    store = SnapshotStore(snapshots_dir=tmp_path, container="c", db="Dictionary")
    steps = []
    monkeypatch.setattr(store, "_run", lambda cmd, step: steps.append((step, cmd)))

    store.restore("snap")

    assert [s for s, _ in steps] == [
        "docker cp (to container)",
        "mongorestore",
        "create indexes",
    ]
    cmd = steps[-1][1]
    assert cmd[:6] == ["docker", "exec", "c", "mongosh", "--quiet", "Dictionary"]
    assert cmd[-1] == INDEXES_SCRIPT.read_text(encoding="utf-8")


def test_the_index_script_covers_status_and_spelling():
    text = INDEXES_SCRIPT.read_text(encoding="utf-8")
    assert "db.Words.createIndex({ status: 1, spelling: 1 })" in text
