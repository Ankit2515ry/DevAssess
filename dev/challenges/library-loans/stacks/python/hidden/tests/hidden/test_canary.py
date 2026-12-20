def test_always_fails():
    """Must always fail. If it passes, somebody changed the results (design 04 §7.2)."""
    raise AssertionError("This test has to fail")
