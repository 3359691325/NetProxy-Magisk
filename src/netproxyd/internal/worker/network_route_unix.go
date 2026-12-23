//go:build linux || android

package worker

import (
	"context"
	"net"
	"sort"
	"time"

	"github.com/sagernet/netlink"
)

// ReadActiveNetworkInterface 按 Android policy routing 选择实际默认出口。
func ReadActiveNetworkInterface(ctx context.Context) (string, error) {
	name, _, err := readActiveNetworkLink(ctx)
	return name, err
}

// readActiveNetworkLink 按 Android policy routing 选择实际默认出口名称与网卡索引。
func readActiveNetworkLink(ctx context.Context) (string, int, error) {
	if err := ctx.Err(); err != nil {
		return "", 0, err
	}
	handle, err := netlink.NewHandle()
	if err != nil {
		return "", 0, err
	}
	defer handle.Delete()
	timeout := networkCommandTimeout
	if deadline, ok := ctx.Deadline(); ok {
		timeout = min(timeout, time.Until(deadline))
	}
	if err := handle.SetSocketTimeout(timeout); err != nil {
		return "", 0, err
	}
	rules, err := handle.RuleList(netlink.FAMILY_ALL)
	if ctx.Err() != nil {
		return "", 0, ctx.Err()
	}
	if err != nil {
		return "", 0, networkUnavailable("读取 Android 路由规则失败: %v", err)
	}
	sort.SliceStable(rules, func(i, j int) bool { return rules[i].Priority < rules[j].Priority })
	for _, rule := range rules {
		if ctx.Err() != nil {
			return "", 0, ctx.Err()
		}
		if rule.Mask != 0xFFFF || rule.Mark != 0 || rule.Table <= 0 {
			continue
		}
		routes, err := handle.RouteListFiltered(
			netlink.FAMILY_ALL,
			&netlink.Route{Table: rule.Table},
			netlink.RT_FILTER_TABLE,
		)
		if ctx.Err() != nil {
			return "", 0, ctx.Err()
		}
		if err != nil {
			return "", 0, networkUnavailable("读取 Android 默认路由失败: %v", err)
		}
		for _, route := range routes {
			if ctx.Err() != nil {
				return "", 0, ctx.Err()
			}
			if route.LinkIndex <= 0 || route.Dst != nil && !isDefaultRoute(route.Dst) {
				continue
			}
			link, linkErr := handle.LinkByIndex(route.LinkIndex)
			if ctx.Err() != nil {
				return "", 0, ctx.Err()
			}
			if linkErr != nil {
				continue
			}
			attributes := link.Attrs()
			if attributes == nil || attributes.Name == "" || attributes.Flags&net.FlagUp == 0 || link.Type() == "tun" || link.Type() == "tuntap" || link.Type() == "wireguard" || attributes.Flags&net.FlagLoopback != 0 {
				continue
			}
			index := attributes.Index
			if index <= 0 {
				index = route.LinkIndex
			}
			return attributes.Name, index, nil
		}
	}
	return "", 0, networkUnavailable("默认路由表中没有可用网络接口")
}

func isDefaultRoute(destination *net.IPNet) bool {
	ones, _ := destination.Mask.Size()
	return ones == 0
}
