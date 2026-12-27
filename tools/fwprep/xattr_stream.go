// SPDX-License-Identifier: GPL-3.0-or-later

package main

import (
	"bufio"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"strings"

	"golang.org/x/sys/unix"
)

const xattrStreamMagic = "IDXATTR1"

func xattrDumpCmd(args []string) error {
	if len(args) != 1 {
		return fmt.Errorf("usage: fwprep xattr-dump DIR")
	}
	return dumpUserXattrs(args[0], os.Stdout)
}

func xattrRestoreCmd(args []string) error {
	if len(args) != 1 {
		return fmt.Errorf("usage: fwprep xattr-restore DIR")
	}
	return restoreUserXattrs(args[0], os.Stdin)
}

func dumpUserXattrs(root string, out io.Writer) error {
	bw := bufio.NewWriterSize(out, 256*1024)
	if _, err := bw.WriteString(xattrStreamMagic); err != nil {
		return err
	}
	var count uint64
	var listBuf = make([]byte, 4096)
	var valBuf = make([]byte, 4096)
	var hdr [4]byte

	writeField := func(b []byte) error {
		binary.LittleEndian.PutUint32(hdr[:], uint32(len(b)))
		if _, err := bw.Write(hdr[:]); err != nil {
			return err
		}
		_, err := bw.Write(b)
		return err
	}

	err := filepath.WalkDir(root, func(p string, d fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return nil
		}
		// Linux only permits user.* xattrs on regular files and directories.
		if !d.IsDir() && !d.Type().IsRegular() {
			return nil
		}
		rel, err := filepath.Rel(root, p)
		if err != nil {
			return err
		}
		n, err := listXattrBuf(p, &listBuf)
		if err != nil || n == 0 {
			return nil
		}
		names := listBuf[:n]
		for len(names) > 0 {
			i := 0
			for i < len(names) && names[i] != 0 {
				i++
			}
			name := string(names[:i])
			if i < len(names) {
				names = names[i+1:]
			} else {
				names = nil
			}
			if !strings.HasPrefix(name, "user.") {
				continue
			}
			vn, err := getXattrBuf(p, name, &valBuf)
			if err != nil {
				continue
			}
			if err := writeField([]byte(filepath.ToSlash(rel))); err != nil {
				return err
			}
			if err := writeField([]byte(name)); err != nil {
				return err
			}
			if err := writeField(valBuf[:vn]); err != nil {
				return err
			}
			count++
		}
		return nil
	})
	if err != nil {
		return err
	}
	if err := bw.Flush(); err != nil {
		return err
	}
	fmt.Fprintf(os.Stderr, "xattr-dump: wrote %d user.* xattrs\n", count)
	return nil
}

func restoreUserXattrs(root string, in io.Reader) error {
	br := bufio.NewReaderSize(in, 256*1024)
	var magic [len(xattrStreamMagic)]byte
	if _, err := io.ReadFull(br, magic[:]); err != nil {
		return fmt.Errorf("read header: %w", err)
	}
	if string(magic[:]) != xattrStreamMagic {
		return fmt.Errorf("invalid xattr stream header")
	}

	var hdr [4]byte
	readField := func(max int) ([]byte, error) {
		if _, err := io.ReadFull(br, hdr[:]); err != nil {
			return nil, err
		}
		n := binary.LittleEndian.Uint32(hdr[:])
		if int(n) > max {
			return nil, fmt.Errorf("field too large: %d", n)
		}
		buf := make([]byte, n)
		if _, err := io.ReadFull(br, buf); err != nil {
			return nil, err
		}
		return buf, nil
	}

	var restored, skipped uint64
	for {
		relBytes, err := readField(65536)
		if errors.Is(err, io.EOF) {
			break
		}
		if err != nil {
			return err
		}
		nameBytes, err := readField(4096)
		if err != nil {
			return err
		}
		valBytes, err := readField(1 << 20)
		if err != nil {
			return err
		}
		rel := filepath.Clean(filepath.FromSlash(string(relBytes)))
		if filepath.IsAbs(rel) || rel == ".." || strings.HasPrefix(rel, ".."+string(filepath.Separator)) {
			return fmt.Errorf("unsafe relative path %q", rel)
		}
		name := string(nameBytes)
		if !strings.HasPrefix(name, "user.") {
			skipped++
			continue
		}
		target := filepath.Join(root, rel)
		if err := setUserXattrWithChmod(target, name, valBytes); err != nil {
			skipped++
			continue
		}
		restored++
	}
	fmt.Fprintf(os.Stderr, "xattr-restore: restored %d user.* xattrs (%d skipped)\n", restored, skipped)
	return nil
}

func listXattrBuf(path string, buf *[]byte) (int, error) {
	for {
		n, err := unix.Llistxattr(path, *buf)
		if err == unix.ERANGE {
			sz, err2 := unix.Llistxattr(path, nil)
			if err2 != nil {
				return 0, err2
			}
			*buf = make([]byte, sz+256)
			continue
		}
		return n, err
	}
}

func getXattrBuf(path, name string, buf *[]byte) (int, error) {
	for {
		n, err := unix.Lgetxattr(path, name, *buf)
		if err == unix.ERANGE {
			sz, err2 := unix.Lgetxattr(path, name, nil)
			if err2 != nil {
				return 0, err2
			}
			*buf = make([]byte, sz+256)
			continue
		}
		return n, err
	}
}

func setUserXattrWithChmod(path, name string, val []byte) error {
	err := unix.Lsetxattr(path, name, val, 0)
	if err == nil {
		return nil
	}
	if !errors.Is(err, unix.EACCES) && !errors.Is(err, unix.EPERM) {
		return err
	}
	fi, statErr := os.Lstat(path)
	if statErr != nil || (!fi.Mode().IsRegular() && !fi.IsDir()) {
		return err
	}
	orig := fi.Mode().Perm()
	if orig&0o200 != 0 {
		return err
	}
	if chmodErr := os.Chmod(path, orig|0o200); chmodErr != nil {
		return err
	}
	err = unix.Lsetxattr(path, name, val, 0)
	_ = os.Chmod(path, orig)
	return err
}
