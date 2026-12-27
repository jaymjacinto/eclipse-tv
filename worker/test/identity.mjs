// All Worker subrequests stay in this local test fixture.
export default {
  async fetch(request) {
    const accepted = () => Response.json({
      id: '11111111-2222-3333-4444-555555555555',
      role: 'authenticated', is_anonymous: false
    });
    // If a redirect were followed the test would incorrectly get a successful key.
    if (request.url === 'https://other.invalid/') return accepted();
    if (request.url !== 'https://api.nuvio.tv/auth/v1/user') throw Error('Unexpected destination');
    switch (request.headers.get('Authorization')) {
      case 'Bearer synthetic-redirect': return Response.redirect('https://other.invalid/',307);
      case 'Bearer synthetic-test-session': return accepted();
      default: return new Response(null,{status:401});
    }
  }
};
