// SPDX-License-Identifier: GPL-3.0-or-later

package main

import (
	"bytes"
	"encoding/binary"
	"os"
	"path/filepath"
	"testing"

	"golang.org/x/sys/unix"
)

func TestDumpAndRestoreUserXattrs(t *testing.T) {
	src := t.TempDir()
	dst := t.TempDir()

	// Regular read-only file with binary user.idroid.owner (embedded NULs) and user.idroid.mode.
	srcFile := filepath.Join(src, "ro.plist")
	dstFile := filepath.Join(dst, "ro.plist")
	if err := os.WriteFile(srcFile, []byte("ok"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(dstFile, []byte("ok"), 0o444); err != nil {
		t.Fatal(err)
	}
	owner := make([]byte, 8)
	binary.LittleEndian.PutUint32(owner[0:4], 501)
	binary.LittleEndian.PutUint32(owner[4:8], 501)
	mode := binary.LittleEndian.AppendUint16(nil, 0o444)

	if err := unix.Lsetxattr(srcFile, "user.idroid.owner", owner, 0); err != nil {
		t.Skipf("filesystem does not support user.* xattrs: %v", err)
	}
	if err := unix.Lsetxattr(srcFile, "user.idroid.mode", mode, 0); err != nil {
		t.Fatal(err)
	}
	if err := os.Chmod(srcFile, 0o444); err != nil {
		t.Fatal(err)
	}

	// Subdirectory with user.com.apple.rootless.
	srcSub := filepath.Join(src, "sub")
	dstSub := filepath.Join(dst, "sub")
	if err := os.Mkdir(srcSub, 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.Mkdir(dstSub, 0o555); err != nil {
		t.Fatal(err)
	}
	defer os.Chmod(dstSub, 0o755)
	if err := unix.Lsetxattr(srcSub, "user.com.apple.rootless", []byte("com.apple.test"), 0); err != nil {
		t.Fatal(err)
	}

	var buf bytes.Buffer
	if err := dumpUserXattrs(src, &buf); err != nil {
		t.Fatalf("dumpUserXattrs: %v", err)
	}
	if err := restoreUserXattrs(dst, &buf); err != nil {
		t.Fatalf("restoreUserXattrs: %v", err)
	}

	gotOwner := make([]byte, 16)
	n, err := unix.Lgetxattr(dstFile, "user.idroid.owner", gotOwner)
	if err != nil || !bytes.Equal(gotOwner[:n], owner) {
		t.Fatalf("owner = %x (%v), want %x", gotOwner[:n], err, owner)
	}
	gotMode := make([]byte, 16)
	n, err = unix.Lgetxattr(dstFile, "user.idroid.mode", gotMode)
	if err != nil || !bytes.Equal(gotMode[:n], mode) {
		t.Fatalf("mode = %x (%v), want %x", gotMode[:n], err, mode)
	}
	if fi, err := os.Lstat(dstFile); err != nil || fi.Mode().Perm() != 0o444 {
		t.Fatalf("read-only file perm = %o (%v), want 0444", fi.Mode().Perm(), err)
	}
	gotRootless := make([]byte, 32)
	n, err = unix.Lgetxattr(dstSub, "user.com.apple.rootless", gotRootless)
	if err != nil || string(gotRootless[:n]) != "com.apple.test" {
		t.Fatalf("rootless = %q (%v)", gotRootless[:n], err)
	}
}
