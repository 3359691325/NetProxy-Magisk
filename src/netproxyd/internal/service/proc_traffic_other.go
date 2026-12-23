//go:build !linux && !android

package service

func collectKernelTrafficIndex() *kernelTrafficIndex {
	return newKernelTrafficIndex()
}
