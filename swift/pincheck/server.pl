#!/usr/bin/perl
# A server for swift/pincheck's checks of a pinned origin, over TLS with a certificate of its own, run on the Mac by
# tools/tvos-mac-check.sh (macOS's own perl has IO::Socket::SSL):
#
#   perl server.pl <cert.pem> <key.pem> <log>     prints "port <n>" once it listens, on 127.0.0.1 alone
#
# It wants "Authorization: old" or "new", words made up for the checks, and logs a line for every request it reads:
# "<path> <old, new or none>", then " range=<the Range>" and " match=<the If-Match>" where they came, then " cookie",
# " origin" or " twice" where one it should not have came with it.
#   /ok           200, its body the same line
#   /away         302 to /landed
#   /locked       401 unless it is "new"
#   /picture.png  a picture of one pixel
#   /socket       a WebSocket, which says "hello"; 401 unless it is "new"
#   /media/<name> a file of the folder media beside this, whole or in part: a film with no sound, as a file and as HLS
# and files made up here, byte i of each i % 251, whole or in part, their ETag "one":
#   /big.mp4      16 MB
#   /endless.mp4  1 GB; "closed /endless.mp4 <n>" is logged where the other end went away after n bytes were written
#   /drop.mp4     2 MB, the connection closed after 300,000 of them where it is asked for from its beginning
#   /weak.mp4     the same, its ETag a weak one
#   /changed.mp4  the same, its ETag "two" where it is asked for from further on
# and playlists, their other files answered as /ok is:
#   /hls/master.m3u8, /hls/low/media.m3u8, /hls/astray.m3u8 (a segment on another origin)
#   /hls/named-alike.mp4   a playlist under a film's name
#   /manifest.mp4          a list of addresses of another kind
use strict;
use warnings;
use IO::Socket::SSL;
use Digest::SHA qw(sha1_base64);
use MIME::Base64 qw(decode_base64);
use File::Basename qw(dirname);

my ($cert, $key, $log) = @ARGV;
my $MEDIA = dirname(__FILE__) . '/media';
my $BLOCK = pack('C*', 0 .. 250) x 512;
my %MADE = ('/big.mp4' => 16 << 20, '/endless.mp4' => 1 << 30, '/drop.mp4' => 2_000_000, '/weak.mp4' => 2_000_000,
  '/changed.mp4' => 2_000_000);
my %LISTS = (
  '/hls/master.m3u8' => <<'END',
#EXTM3U
#EXT-X-VERSION:7
#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="Words, all",URI="words.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=1000,SUBTITLES="s"
low/media.m3u8?v=1
END
  '/hls/low/media.m3u8' => <<'END',
#EXTM3U
#EXT-X-TARGETDURATION:4
#EXT-X-KEY:METHOD=AES-128,URI="data:;base64,MDEyMzQ1Njc4OWFiY2RlZg==",IV=0x00000000000000000000000000000001
#EXT-X-MAP:URI="../init.m4s"
#EXTINF:4,
/hls/low/a.m4s?x=1
#EXTINF:4,
b.m4s
END
  '/hls/astray.m3u8' => <<'END',
#EXTM3U
#EXT-X-TARGETDURATION:4
#EXTINF:4,
https://elsewhere.invalid/a.ts
#EXT-X-ENDLIST
END
);
$LISTS{'/hls/named-alike.mp4'} = $LISTS{'/hls/low/media.m3u8'};
my $PIXEL = decode_base64('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==');
$SIG{CHLD} = 'IGNORE';
$SIG{PIPE} = 'IGNORE';
$| = 1;

my $server = IO::Socket::SSL->new(LocalAddr => '127.0.0.1', LocalPort => 0, Listen => 32, ReuseAddr => 1,
  SSL_server => 1, SSL_cert_file => $cert, SSL_key_file => $key, SSL_startHandshake => 0) or die "no server: $!\n";
print 'port ' . $server->sockport() . "\n";

sub logged {
  open my $to, '>>', $log or return;
  syswrite $to, "$_[0]\n";
  close $to;
}

# the method of the request being answered: a HEAD has no body
my $method = 'GET';

sub answer {
  my ($c, $status, $body, @headers) = @_;
  print $c join("\r\n", "HTTP/1.1 $status", 'Content-Length: ' . length($body), @headers, '', '') . ($method eq 'HEAD' ? '' : $body);
}

# `$size` bytes, or the part of them the Range asks for: `$more->($from, $n)` gives some of the $n from $from on
sub parts {
  my ($c, $path, $range, $size, $tag, $type, $stop, $more) = @_;
  my ($from, $to) = (0, $size - 1);
  my ($status, @said) = ('200 OK');
  if (($range // '') =~ /^bytes=(\d+)-(\d*)$/) {
    $from = $1;
    $to = $2 if length $2 && $2 < $size;
    if ($from >= $size) { answer($c, '416 Range Not Satisfiable', '', "Content-Range: bytes */$size", "ETag: $tag"); return 1 }
    ($status, @said) = ('206 Partial Content', "Content-Range: bytes $from-$to/$size");
  }
  my $left = $to - $from + 1;
  my $sent = 0;
  print $c join("\r\n", "HTTP/1.1 $status", "Content-Length: $left", 'Accept-Ranges: bytes', "ETag: $tag",
    "Content-Type: $type", @said, '', '');
  return 1 if $method eq 'HEAD';
  while ($left > 0) {
    # the connection dropped part of the way
    return 0 if $stop && $sent >= $stop;
    my $n = $stop && $stop - $sent < $left ? $stop - $sent : $left;
    my $some = $more->($from + $sent, $n);
    if (!print $c $some) { logged("closed $path $sent"); return 0 }
    $sent += length $some;
    $left -= length $some;
  }
  return 1;
}

sub made {
  my ($from, $n) = @_;
  $n = 65536 if $n > 65536;
  return substr($BLOCK, $from % 251, $n);
}

sub filed {
  my ($c, $path, $range) = @_;
  my $name = "$MEDIA/" . substr($path, 7);
  my $body;
  if (open my $in, '<:raw', $name) {
    local $/;
    $body = <$in>;
    close $in;
  }
  if (!defined $body) { answer($c, '404 Not Found', ''); return 1 }
  my $type = $path =~ /m3u8$/ ? 'application/vnd.apple.mpegurl' : $path =~ /ts$/ ? 'video/mp2t' : 'video/mp4';
  return parts($c, $path, $range, length $body, '"film"', $type, 0, sub { substr($body, $_[0], $_[1]) });
}

sub serve {
  my $c = shift;
  while (defined(my $first = <$c>)) {
    ($method, my $path) = split ' ', $first;
    my (%h, $twice);
    while (defined(my $line = <$c>)) {
      $line =~ s/\r?\n$//;
      last if $line eq '';
      my ($name, $value) = split /:\s*/, $line, 2;
      $twice = 1 if exists $h{lc $name} && lc $name eq 'authorization';
      $h{lc $name} = $value;
    }
    my $auth = $h{authorization} // 'none';
    my $said = "$path $auth" . (exists $h{range} ? " range=$h{range}" : '') .
      (exists $h{'if-match'} ? " match=$h{'if-match'}" : '') . (exists $h{cookie} ? ' cookie' : '') .
      (exists $h{origin} ? ' origin' : '') . ($twice ? ' twice' : '');
    logged($said);
    (my $file = $path) =~ s/\?.*//;
    if ($path eq '/away') { answer($c, '302 Found', '', 'Location: /landed') }
    elsif (($path eq '/locked' || $path eq '/socket') && $auth ne 'new') {
      answer($c, '401 Unauthorized', 'no', 'WWW-Authenticate: Basic realm="pincheck"');
    }
    elsif ($path eq '/socket') {
      my $accept = sha1_base64($h{'sec-websocket-key'} . '258EAFA5-E914-47DA-95CA-C5AB0DC85B11') . '=';
      print $c join("\r\n", 'HTTP/1.1 101 Switching Protocols', 'Upgrade: websocket', 'Connection: Upgrade',
        "Sec-WebSocket-Accept: $accept", '', '') . "\x81\x05hello";
      # whatever is said to it is not read as a request; it goes on until the other end closes
      my $rest;
      while (read $c, $rest, 1) { }
      return;
    }
    elsif ($path eq '/picture.png') { answer($c, '200 OK', $PIXEL, 'Content-Type: image/png') }
    elsif ($LISTS{$file}) { answer($c, '200 OK', $LISTS{$file}, 'Content-Type: text/plain') }
    elsif ($file eq '/manifest.mp4') { answer($c, '200 OK', '<?xml version="1.0"?><MPD></MPD>' . ' ' x 64) }
    elsif ($file =~ m{^/media/[a-z0-9]+\.[a-z0-9]+$}) { filed($c, $file, $h{range}) or return }
    elsif ($MADE{$file}) {
      my $on = ($h{range} // '') =~ /^bytes=[1-9]/;
      my $tag = $file eq '/weak.mp4' ? 'W/"one"' : $file eq '/changed.mp4' && $on ? '"two"' : '"one"';
      my $stop = $file =~ m{^/(drop|weak|changed)} && !$on ? 300_000 : 0;
      parts($c, $file, $h{range}, $MADE{$file}, $tag, 'video/mp4', $stop, \&made) or return;
    }
    else { answer($c, '200 OK', $said, 'Content-Type: text/plain', 'Set-Cookie: kept=yes') }
  }
}

while (1) {
  my $c = $server->accept() or next;
  my $pid = fork();
  if (defined $pid && $pid == 0) {
    # (the handshake in the child, so one that is never finished holds up nobody)
    if (IO::Socket::SSL->start_SSL($c, SSL_server => 1, SSL_cert_file => $cert, SSL_key_file => $key)) { serve($c) }
    exit 0;
  }
  close $c;
}
